package minichat_ok.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.Consumer;

import minichat_ok.common.Protocol;

/**
 * Xử lý dữ liệu của một client trên một luồng riêng (giai đoạn 3).
 *
 * <p>Khi bắt đầu: gửi {@code NAME|<ten duoc cap>} cho client, đăng ký vào danh sách
 * của {@link ChatServer} rồi server phát thông báo tham gia và danh sách online cho
 * mọi người. Các lệnh được chấp nhận từ client:</p>
 * <ul>
 *   <li>{@code MSG|<noi dung>} – tin nhắn phòng chung (phát cho tất cả);</li>
 *   <li>{@code PRIV|<nguoi nhan>|<noi dung>} – tin nhắn riêng 1-1;</li>
 *   <li>{@code GROUP_CREATE|<thanh vien,...>} – tạo nhóm;</li>
 *   <li>{@code GMSG|<ma nhom>|<noi dung>} – tin nhắn nhóm;</li>
 *   <li>{@code GLEAVE|<ma nhom>} – rời nhóm;</li>
 *   <li>{@code USERS} – yêu cầu danh sách client đang online.</li>
 * </ul>
 *
 * <p>Dòng không có tiền tố được coi là tin nhắn công khai (tương thích với client
 * giai đoạn 1, ví dụ khi thử bằng telnet). Mọi tiền tố lạ khác đều bị từ chối bằng
 * {@code ERR|BAD_REQUEST} để tránh việc nội dung riêng bị phát nhầm vào phòng chung.</p>
 *
 * <p>Lớp này chịu trách nhiệm bảo đảm an toàn luồng khi ghi: mọi lần gửi dữ liệu đều
 * đi qua {@link #sendLine(String)} có khóa riêng và kiểm tra trạng thái đóng.</p>
 */
public class ClientHandler implements Runnable {

    private final Socket socket;
    private final ChatServer server;
    private final Consumer<String> logger;
    private final String clientAddress;
    private volatile String clientName;
    private final Object writeLock = new Object();

    /** Thời gian tối đa (ms) client được phép chờ để gửi yêu cầu đăng nhập/đăng ký. */
    private static final int JOIN_TIMEOUT_MS = 30_000;

    private BufferedReader in;
    private PrintWriter out;
    private volatile boolean closed;
    private volatile boolean joined;

    /**
     * @param socket socket đã được accept
     * @param server server quản lý client này
     * @param logger nơi nhận nhật ký (có thể null)
     */
    public ClientHandler(Socket socket, ChatServer server, Consumer<String> logger) {
        this.socket = socket;
        this.server = server;
        this.logger = (logger != null) ? logger : message -> {
            // Không có nơi nhận nhật ký: bỏ qua.
        };
        this.clientAddress = ChatServer.describe(socket);
    }

    @Override
    public void run() {
        try {
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

            // Bước 1: chờ yêu cầu đăng ký (REGISTER) hoặc đăng nhập (LOGIN).
            socket.setSoTimeout(JOIN_TIMEOUT_MS);
            String firstLine;
            try {
                firstLine = in.readLine();
            } catch (SocketTimeoutException e) {
                firstLine = null;
            }
            if (firstLine == null) {
                sendLine(Protocol.joinDenyMessage("Hết thời gian chờ đăng nhập hoặc đăng ký."));
                log("Đóng kết nối do không nhận được yêu cầu xác thực: " + clientAddress);
                return;
            }
            socket.setSoTimeout(0);

            String firstType = Protocol.typeOf(firstLine);
            if (Protocol.TYPE_REGISTER.equals(firstType)) {
                handleRegister(firstLine);
                return;
            }
            if (!Protocol.TYPE_LOGIN.equals(firstType)) {
                sendLine(Protocol.joinDenyMessage(
                        "Bạn phải đăng nhập (LOGIN) hoặc đăng ký (REGISTER) trước khi vào phòng chat."));
                log("Từ chối kết nối chưa xác thực từ " + clientAddress);
                return;
            }

            String[] loginParts = Protocol.fields(firstLine, 3);
            if (loginParts.length < 3) {
                sendLine(Protocol.joinDenyMessage("Yêu cầu đăng nhập phải có dạng LOGIN|tai-khoan|mat-khau."));
                return;
            }
            String authError = server.authenticateAndReserve(loginParts[1], loginParts[2], this);
            if (authError != null) {
                sendLine(Protocol.joinDenyMessage(authError));
                log("Đăng nhập thất bại cho \"" + loginParts[1].trim() + "\" (" + clientAddress + "): " + authError);
                return;
            }
            Thread.currentThread().setName("client-" + clientName);

            // Bước 2: kiểm tra trạng thái server/duyệt (mặc định tự động chấp nhận).
            if (!server.requestJoin(this)) {
                sendLine(Protocol.joinDenyMessage("Server đã từ chối yêu cầu kết nối."));
                return;
            }

            // Bước 3: gửi xác nhận đăng nhập thành công và đăng ký vào phòng.
            if (isClosed() || !sendLine(Protocol.joinOkMessage(clientName))) {
                return;
            }
            joined = true;
            if (!server.registerHandler(this)) {
                return;
            }

            String line;
            while (!closed && (line = in.readLine()) != null) {
                handleLine(line);
            }

            if (!closed) {
                log(clientName + " đã ngắt kết nối.");
            }
        } catch (IOException e) {
            if (!closed) {
                log("Lỗi dữ liệu với " + describeSelf() + ": " + e.getMessage());
            }
        } finally {
            close();
            server.removeHandler(this);
        }
    }

    /**
     * Xử lý một dòng nhận được từ client.
     *
     * <p>Client chỉ được gửi các lệnh được liệt kê ở Javadoc của lớp. Các loại do
     * server sinh ra ({@code NAME}, {@code SYS}, {@code GROUP}, {@code GLEFT},
     * {@code ERR}) bị bỏ qua nếu client tự gửi lên để tránh giả mạo.</p>
     */
    private void handleLine(String line) {
        if (line == null) {
            return;
        }
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        String type = Protocol.typeOf(trimmed);
        switch (type) {
            case Protocol.TYPE_CHAT -> handlePublicText(Protocol.clientChatText(trimmed).trim());
            case Protocol.TYPE_IMAGE -> handlePublicImage(trimmed);
            case Protocol.TYPE_PRIVATE -> handlePrivateMessage(trimmed);
            case Protocol.TYPE_PRIVATE_IMAGE -> handlePrivateImage(trimmed);
            case Protocol.TYPE_GROUP_MESSAGE -> handleGroupMessage(trimmed);
            case Protocol.TYPE_GROUP_IMAGE -> handleGroupImage(trimmed);
            case Protocol.TYPE_GROUP_CREATE -> handleGroupCreate(trimmed);
            case Protocol.TYPE_GROUP_LEAVE -> handleGroupLeave(trimmed);
            case Protocol.TYPE_GROUP_JOIN -> handleGroupJoin(trimmed);
            case Protocol.TYPE_GROUP_APPROVE -> handleGroupApprove(trimmed, true);
            case Protocol.TYPE_GROUP_REFUSE -> handleGroupApprove(trimmed, false);
            case Protocol.TYPE_GROUP_ADD_MEMBER -> handleGroupAddMember(trimmed);
            case Protocol.TYPE_GROUP_KICK_MEMBER -> handleGroupKickMember(trimmed);
            case Protocol.TYPE_GROUP_RENAME -> handleGroupRename(trimmed);
            case Protocol.TYPE_GROUP_DESTROY -> handleGroupDestroy(trimmed);
            case Protocol.TYPE_USERS -> {
                log(clientName + " yêu cầu danh sách client đang online.");
                server.sendUserList(this);
            }
            case Protocol.TYPE_GROUP_LIST_REQUEST -> {
                log(clientName + " yêu cầu danh sách nhóm.");
                server.sendGroupList(this);
            }
            case Protocol.TYPE_NAME, Protocol.TYPE_SYSTEM, Protocol.TYPE_GROUP,
                    Protocol.TYPE_GROUP_LEFT, Protocol.TYPE_GROUP_DELETE,
                    Protocol.TYPE_GROUP_JOIN_RESULT, Protocol.TYPE_GROUP_LIST_ITEM,
                    Protocol.TYPE_GROUP_LIST_END, Protocol.TYPE_GROUP_REQUESTS_ITEM,
                    Protocol.TYPE_GROUP_REQUESTS_END, Protocol.TYPE_ERROR,
                    Protocol.TYPE_JOIN_OK, Protocol.TYPE_JOIN_DENY,
                    Protocol.TYPE_REGISTER_OK, Protocol.TYPE_REGISTER_FAIL ->
                    log("Bỏ qua dòng " + type + " không hợp lệ từ " + clientName);
            case Protocol.TYPE_JOIN, Protocol.TYPE_LOGIN, Protocol.TYPE_REGISTER -> {
                if (joined) {
                    log("Bỏ qua yêu cầu " + type + " lặp lại từ " + clientName);
                }
            }
            default -> {
                if (trimmed.indexOf('|') >= 0) {
                    // Tiền tố lạ: không được phát vào phòng chung vì có thể là nội dung riêng.
                    log("Từ chối dòng không hợp lệ từ " + clientName + ": " + trimmed);
                    sendError(Protocol.ERROR_BAD_REQUEST, "Lệnh không hợp lệ.");
                } else {
                    // Tương thích ngược: dòng không có tiền tố là tin nhắn công khai.
                    handlePublicText(trimmed);
                }
            }
        }
    }

    private void handleRegister(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3) {
            sendLine(Protocol.registerFailMessage("Yêu cầu đăng ký phải có dạng REGISTER|tai-khoan|mat-khau."));
            return;
        }
        String username = parts[1].trim();
        String error = server.registerAccount(username, parts[2]);
        if (error != null) {
            sendLine(Protocol.registerFailMessage(error));
            log("Đăng ký thất bại cho \"" + username + "\" (" + clientAddress + "): " + error);
            return;
        }
        sendLine(Protocol.registerOkMessage("Đăng ký tài khoản \"" + username + "\" thành công."));
        log("Đã đăng ký tài khoản mới \"" + username + "\" từ " + clientAddress + ".");
    }

    private void handlePublicText(String text) {
        if (!validateText(text)) {
            return;
        }
        log("Nhận từ " + clientName + ": " + text);
        server.broadcastPublicMessage(clientName, text);
    }

    private void handlePublicImage(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Lệnh gửi ảnh phải có dạng IMG|ten-tep|du-lieu.");
            return;
        }
        String fileName = Protocol.sanitizeFileName(parts[1]);
        String base64 = parts[2].trim();
        int byteCount = validateBase64Image(base64);
        if (byteCount < 0) {
            return;
        }
        server.broadcastPublicImage(clientName, fileName, base64, byteCount);
    }

    private void handlePrivateImage(String line) {
        String[] parts = Protocol.fields(line, 4);
        if (parts.length < 4) {
            sendError(Protocol.ERROR_BAD_REQUEST,
                    "Lệnh gửi ảnh riêng phải có dạng PIMG|nguoi-nhan|ten-tep|du-lieu.");
            return;
        }
        String target = parts[1].trim();
        String fileName = Protocol.sanitizeFileName(parts[2]);
        String base64 = parts[3].trim();
        if (target.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu tên người nhận.");
            return;
        }
        int byteCount = validateBase64Image(base64);
        if (byteCount < 0) {
            return;
        }
        server.sendPrivateImage(clientName, target, fileName, base64, byteCount);
    }

    private void handleGroupImage(String line) {
        String[] parts = Protocol.fields(line, 4);
        if (parts.length < 4) {
            sendError(Protocol.ERROR_BAD_REQUEST,
                    "Lệnh gửi ảnh nhóm phải có dạng GIMG|ma-nhom|ten-tep|du-lieu.");
            return;
        }
        String groupId = parts[1].trim();
        String fileName = Protocol.sanitizeFileName(parts[2]);
        String base64 = parts[3].trim();
        if (groupId.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm.");
            return;
        }
        int byteCount = validateBase64Image(base64);
        if (byteCount < 0) {
            return;
        }
        server.sendGroupImage(clientName, groupId, fileName, base64, byteCount);
    }

    private int validateBase64Image(String base64) {
        if (base64 == null || base64.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Dữ liệu hình ảnh bị trống.");
            return -1;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Dữ liệu hình ảnh Base64 không hợp lệ.");
            return -1;
        }
        if (decoded.length == 0) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Tệp hình ảnh rỗng.");
            return -1;
        }
        if (decoded.length > Protocol.MAX_IMAGE_BYTES) {
            sendError(Protocol.ERROR_MESSAGE_TOO_LONG,
                    "Hình ảnh quá lớn. Dung lượng tối đa là "
                            + (Protocol.MAX_IMAGE_BYTES / (1024 * 1024)) + " MB.");
            return -1;
        }
        return decoded.length;
    }

    private void handlePrivateMessage(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Tin nhắn riêng phải có dạng PRIV|nguoi-nhan|noi-dung.");
            return;
        }
        String target = parts[1].trim();
        String text = parts[2].trim();
        if (target.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu tên người nhận.");
            return;
        }
        if (!validateText(text)) {
            return;
        }
        server.sendPrivateMessage(clientName, target, text);
    }

    private void handleGroupMessage(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Tin nhắn nhóm phải có dạng GMSG|ma-nhom|noi-dung.");
            return;
        }
        String groupId = parts[1].trim();
        String text = parts[2].trim();
        if (groupId.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm.");
            return;
        }
        if (!validateText(text)) {
            return;
        }
        server.sendGroupMessage(clientName, groupId, text);
    }

    private void handleGroupCreate(String line) {
        String[] parts = Protocol.fields(line, 3);
        String csv = (parts.length >= 2) ? parts[1] : "";
        String groupName = (parts.length >= 3) ? parts[2].trim() : null;
        log("Nhận yêu cầu tạo nhóm từ " + clientName + " với thành viên: " + csv
                + ((groupName != null && !groupName.isEmpty()) ? " (tên: " + groupName + ")" : ""));
        server.createGroup(clientName, Protocol.parseNameList(csv), groupName);
    }

    private void handleGroupLeave(String line) {
        String groupId = Protocol.payload(line).trim();
        if (groupId.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm.");
            return;
        }
        server.leaveGroup(clientName, groupId);
    }

    /**
     * Xử lý lệnh {@code GJOIN|ma-nhom}: client xin vào nhóm, chờ trưởng nhóm duyệt.
     */
    private void handleGroupJoin(String line) {
        String groupId = Protocol.payload(line).trim();
        if (groupId.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm.");
            return;
        }
        server.requestJoinGroup(clientName, groupId);
    }

    /**
     * Xử lý lệnh {@code GAPPROVE|ma-nhom|ten} hoặc {@code GREFUSE|ma-nhom|ten}:
     * trưởng nhóm duyệt/từ chối yêu cầu tham gia.
     */
    private void handleGroupApprove(String line, boolean accept) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3) {
            sendError(Protocol.ERROR_BAD_REQUEST,
                    "Lệnh duyệt phải có dạng GAPPROVE|ma-nhom|ten-client.");
            return;
        }
        String groupId = parts[1].trim();
        String requester = parts[2].trim();
        if (groupId.isEmpty() || requester.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm hoặc tên client cần duyệt.");
            return;
        }
        server.resolveGroupJoin(clientName, groupId, requester, accept);
    }

    /**
     * Xử lý lệnh {@code GADD|ma-nhom|ten}: trưởng nhóm thêm trực tiếp một thành viên.
     */
    private void handleGroupAddMember(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3 || parts[1].trim().isEmpty() || parts[2].trim().isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Lệnh thêm thành viên phải có dạng GADD|ma-nhom|ten-client.");
            return;
        }
        server.addMemberByOwner(clientName, parts[1].trim(), parts[2].trim());
    }

    /**
     * Xử lý lệnh {@code GKICK|ma-nhom|ten}: trưởng nhóm xóa một thành viên khỏi nhóm.
     */
    private void handleGroupKickMember(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3 || parts[1].trim().isEmpty() || parts[2].trim().isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Lệnh xóa thành viên phải có dạng GKICK|ma-nhom|ten-client.");
            return;
        }
        server.removeMemberByOwner(clientName, parts[1].trim(), parts[2].trim());
    }

    /**
     * Xử lý lệnh {@code GRENAME|ma-nhom|ten-moi}: trưởng nhóm đổi tên nhóm.
     */
    private void handleGroupRename(String line) {
        String[] parts = Protocol.fields(line, 3);
        if (parts.length < 3) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Lệnh đổi tên phải có dạng GRENAME|ma-nhom|ten-moi.");
            return;
        }
        String groupId = parts[1].trim();
        String name = parts[2].trim();
        if (groupId.isEmpty() || name.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm hoặc tên nhóm mới.");
            return;
        }
        server.renameGroupByOwner(clientName, groupId, name);
    }

    /**
     * Xử lý lệnh {@code GDELETE|ma-nhom}: trưởng nhóm xóa hẳn nhóm.
     */
    private void handleGroupDestroy(String line) {
        String groupId = Protocol.payload(line).trim();
        if (groupId.isEmpty()) {
            sendError(Protocol.ERROR_BAD_REQUEST, "Thiếu mã nhóm.");
            return;
        }
        server.deleteGroupByOwner(clientName, groupId);
    }

    /**
     * Kiểm tra nội dung tin nhắn và gửi lỗi nếu không hợp lệ.
     */
    private boolean validateText(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        if (text.length() > Protocol.MAX_MESSAGE_LENGTH) {
            log("Từ chối tin nhắn quá dài (" + text.length() + " ký tự) từ " + clientName);
            sendError(Protocol.ERROR_MESSAGE_TOO_LONG,
                    "Tin nhắn quá dài (" + text.length() + " ký tự). Tối đa "
                            + Protocol.MAX_MESSAGE_LENGTH + " ký tự.");
            return false;
        }
        return true;
    }

    private void sendError(String code, String message) {
        sendLine(Protocol.errorMessage(code, message));
    }

    /**
     * Gửi một dòng giao thức tới client này. An toàn khi nhiều luồng cùng gọi
     * (ví dụ nhiều handler cùng broadcast) và không bao giờ ghi lên socket đã đóng.
     *
     * @param line dòng cần gửi (chưa gồm ký tự xuống dòng)
     * @return {@code true} nếu gửi thành công, {@code false} nếu kết nối đã đóng/lỗi
     */
    public boolean sendLine(String line) {
        if (line == null) {
            return false;
        }
        synchronized (writeLock) {
            PrintWriter writer = this.out;
            if (closed || socket.isClosed() || writer == null) {
                return false;
            }
            // Luôn dùng '\n' để hai bên thống nhất ký tự xuống dòng.
            writer.print(line + "\n");
            writer.flush();
            return !writer.checkError();
        }
    }

    /**
     * Đóng kết nối và giải phóng tài nguyên. An toàn khi gọi nhiều lần hoặc từ
     * luồng khác (ví dụ khi server dừng).
     */
    public void close() {
        if (closed) {
            return;
        }
        closed = true;

        try {
            if (!socket.isClosed()) {
                // Đóng socket trước để đánh thức luồng đang chờ đọc dữ liệu.
                socket.close();
            }
        } catch (IOException ignored) {
            // Không còn gì để xử lý khi đóng socket.
        }

        if (out != null) {
            out.close();
            out = null;
        }
        try {
            if (in != null) {
                in.close();
            }
        } catch (IOException ignored) {
            // Luồng đọc đã bị đóng theo socket.
        }
        in = null;
    }

    public String getClientName() {
        return clientName;
    }

    void setClientName(String clientName) {
        this.clientName = clientName;
    }

    public String getClientAddress() {
        return clientAddress;
    }

    /**
     * @return {@code true} nếu handler đã được đóng (không nên gửi thêm dữ liệu)
     */
    public boolean isClosed() {
        return closed || socket.isClosed();
    }

    private String describeSelf() {
        String label = (clientName != null) ? clientName : "Chưa đăng nhập";
        return label + " (" + clientAddress + ")";
    }

    private void log(String message) {
        logger.accept(message);
    }
}
