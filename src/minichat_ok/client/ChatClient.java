package minichat_ok.client;

// Luồng đọc/ghi dữ liệu văn bản qua Socket phía Client (BufferedReader, PrintWriter)
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
// Lớp Java Socket TCP phía Client kết nối tới địa chỉ IP + cổng (InetSocketAddress) của Server
import java.net.InetSocketAddress;
import java.net.Socket;
// Bảng mã UTF-8 khi gửi/nhận tin nhắn tiếng Việt qua mạng
import java.nio.charset.StandardCharsets;
// Danh sách, Map và Base64 (mã hóa/giải mã dữ liệu ảnh thành chuỗi 1 dòng để gửi qua Socket)
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// Callback đơn giản dùng cho constructor tương thích giai đoạn 2
import java.util.function.BiConsumer;
import java.util.function.Consumer;

// Mô hình tóm tắt nhóm và quy ước giao thức dùng chung với Server
import minichat_ok.common.GroupSummary;
import minichat_ok.common.Protocol;

/**
 * Kết nối TCP phía client tới {@code ChatServer} (giai đoạn 3).
 *
 * <p>Giao thức: văn bản UTF-8, mỗi khung tin là một dòng kết thúc bằng {@code '\n'}
 * (xem {@link Protocol}). Dữ liệu được nhận trên luồng nền riêng
 * ("client-receiver") nên giao diện Swing không bị treo. Sự kiện được chuyển ra
 * ngoài qua {@link ChatClientListener}.</p>
 *
 * <p>Các callback đều được gọi từ luồng nền; lớp giao diện phải tự chuyển sang
 * EDT (ví dụ {@code SwingUtilities.invokeLater}) trước khi cập nhật Swing.</p>
 */
public class ChatClient {

    private static final int CONNECT_TIMEOUT_MS = 5000;

    /** Thời gian tối đa (ms) chờ Server chấp nhận yêu cầu tham gia. */
    private static final int JOIN_TIMEOUT_MS = 60_000;

    private final ChatClientListener listener;

    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private Thread receiverThread;

    /** Khóa báo kết quả duyệt (JOIN_OK / JOIN_DENY) từ luồng nhận dữ liệu. */
    private final Object joinLock = new Object();

    /**
     * Bộ đệm ghép các dòng {@code GALL} thành một ảnh chụp danh sách nhóm.
     * Chỉ được dùng trên luồng nhận dữ liệu nên không cần đồng bộ.
     */
    private final List<GroupSummary> groupListBuffer = new ArrayList<>();

    /**
     * Bộ đệm ghép các dòng {@code GJREQ} (yêu cầu chờ duyệt theo nhóm).
     * Chỉ được dùng trên luồng nhận dữ liệu nên không cần đồng bộ.
     */
    private final Map<String, List<String>> groupRequestBuffer = new LinkedHashMap<>();

    private volatile boolean connected;
    private volatile boolean intentionalDisconnect;
    private volatile boolean joinApproved;
    private volatile String joinDenyReason;
    private volatile String clientName;
    private String host;
    private int port;

    /**
     * @param listener nơi nhận sự kiện; có thể là {@code null} nếu không cần sự kiện nào
     */
    public ChatClient(ChatClientListener listener) {
        this.listener = (listener != null) ? listener : new ChatClientListener() {
            // Không quan tâm sự kiện nào.
        };
    }

    /**
     * Constructor tương thích với giai đoạn 2 (bốn callback riêng lẻ).
     *
     * @param onChatMessage    nhận (tên người gửi, nội dung) của tin nhắn công khai
     * @param onSystemMessage  nhận thông báo hệ thống (tham gia, rời phòng, server dừng...)
     * @param onNameAssigned   nhận tên định danh do server cấp ngay sau khi kết nối
     * @param onConnectionLost nhận lý do khi kết nối bị mất ngoài ý muốn
     */
    public ChatClient(BiConsumer<String, String> onChatMessage,
                      Consumer<String> onSystemMessage,
                      Consumer<String> onNameAssigned,
                      Consumer<String> onConnectionLost) {
        this(new ChatClientListener() {
            @Override
            public void onChatMessage(String sender, String text) {
                if (onChatMessage != null) {
                    onChatMessage.accept(sender, text);
                }
            }

            @Override
            public void onSystemMessage(String message) {
                if (onSystemMessage != null) {
                    onSystemMessage.accept(message);
                }
            }

            @Override
            public void onNameAssigned(String name) {
                if (onNameAssigned != null) {
                    onNameAssigned.accept(name);
                }
            }

            @Override
            public void onConnectionLost(String reason) {
                if (onConnectionLost != null) {
                    onConnectionLost.accept(reason);
                }
            }
        });
    }

    /**
     * Đăng nhập vào server bằng tài khoản đã đăng ký. Đây là thao tác blocking nên phải
     * gọi từ luồng nền để không làm treo giao diện.
     *
     * @param host     địa chỉ IP hoặc tên miền của server
     * @param port     cổng lắng nghe của server
     * @param username tên đăng nhập
     * @param password mật khẩu
     * @throws IOException              nếu không kết nối được hoặc sai thông tin đăng nhập
     * @throws IllegalStateException    nếu client đang kết nối
     * @throws IllegalArgumentException nếu tham số không hợp lệ
     */
    public void login(String host, int port, String username, String password) throws IOException {
        String user = (username != null) ? username.trim() : "";
        String pass = (password != null) ? password : "";
        if (user.isEmpty()) {
            throw new IllegalArgumentException("Tên đăng nhập không được để trống.");
        }
        if (pass.isEmpty() || pass.indexOf('\r') >= 0 || pass.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Mật khẩu không hợp lệ.");
        }

        // Bước 1: mở Socket TCP, bật luồng đọc nền và gửi gói LOGIN|user|pass.
        openConnection(host, port, Protocol.loginMessage(user, pass));

        // Bước 2: chờ Server trả lời JOIN_OK hoặc JOIN_DENY trong tối đa 60 giây.
        if (!awaitJoinDecision(JOIN_TIMEOUT_MS)) {
            String reason = (joinDenyReason != null) ? joinDenyReason
                    : "Hết thời gian chờ Server phản hồi đăng nhập.";
            // Chủ động đóng nên receiveLoop không báo "mất kết nối" lần nữa.
            intentionalDisconnect = true;
            closeResources();
            connected = false;
            clientName = null;
            throw new IOException(reason);
        }
    }

    /**
     * Gửi yêu cầu đăng ký tài khoản mới tới server qua socket TCP. Đây là thao tác
     * blocking nên phải gọi từ luồng nền.
     *
     * @param host     địa chỉ IP hoặc tên miền của server
     * @param port     cổng lắng nghe của server
     * @param username tên đăng nhập muốn đăng ký
     * @param password mật khẩu
     * @return thông báo thành công từ server
     * @throws IOException              nếu không kết nối được hoặc server từ chối đăng ký
     * @throws IllegalArgumentException nếu tham số không hợp lệ
     */
    public static String register(String host, int port, String username, String password) throws IOException {
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("Địa chỉ IP không được để trống.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Cổng không hợp lệ: " + port + " (phải nằm trong khoảng 1..65535)");
        }
        String user = (username != null) ? username.trim() : "";
        String pass = (password != null) ? password : "";
        if (user.isEmpty()) {
            throw new IllegalArgumentException("Tên đăng nhập không được để trống.");
        }
        if (pass.isEmpty() || pass.indexOf('\r') >= 0 || pass.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Mật khẩu không hợp lệ.");
        }

        // Mở một Socket TCP ngắn hạn chỉ để gửi REGISTER và nhận kết quả rồi đóng luôn.
        try (Socket regSocket = new Socket()) {
            regSocket.connect(new InetSocketAddress(host.trim(), port), CONNECT_TIMEOUT_MS);
            regSocket.setSoTimeout(JOIN_TIMEOUT_MS);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(regSocket.getInputStream(), StandardCharsets.UTF_8));
            PrintWriter writer = new PrintWriter(
                    new OutputStreamWriter(regSocket.getOutputStream(), StandardCharsets.UTF_8), true);

            // Gửi yêu cầu đăng ký và đẩy dữ liệu đi ngay (flush).
            writer.print(Protocol.registerMessage(user, pass) + "\n");
            writer.flush();
            if (writer.checkError()) {
                throw new IOException("Không gửi được yêu cầu đăng ký tới server.");
            }

            // Đọc 1 dòng phản hồi REGISTER_OK hoặc REGISTER_FAIL từ Server.
            String response = reader.readLine();
            if (response == null) {
                throw new IOException("Server đóng kết nối mà không phản hồi yêu cầu đăng ký.");
            }
            String type = Protocol.typeOf(response);
            if (Protocol.TYPE_REGISTER_OK.equals(type)) {
                return Protocol.payload(response).trim();
            }
            if (Protocol.TYPE_REGISTER_FAIL.equals(type) || Protocol.TYPE_JOIN_DENY.equals(type)) {
                String reason = Protocol.payload(response).trim();
                throw new IOException(reason.isEmpty() ? "Đăng ký thất bại." : reason);
            }
            throw new IOException("Phản hồi không hợp lệ từ server: " + response);
        }
    }

    /**
     * Mở socket, khởi động luồng nhận và gửi gói tin xác thực đầu tiên.
     *
     * <p>Phần chờ phản hồi nằm ngoài khóa của đối tượng (xem {@link #login}) để
     * {@code receiveLoop} vẫn đóng được tài nguyên khi Server ngắt kết nối.</p>
     */
    private synchronized void openConnection(String host, int port, String initialLine) throws IOException {
        if (connected) {
            throw new IllegalStateException("Client đã kết nối tới " + this.host + ":" + this.port);
        }
        if (host == null || host.trim().isEmpty()) {
            throw new IllegalArgumentException("Địa chỉ IP không được để trống.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Cổng không hợp lệ: " + port + " (phải nằm trong khoảng 1..65535)");
        }

        // Kết nối Socket TCP tới IP:Port của Server (có timeout 5s tránh treo lâu).
        String targetHost = host.trim();
        Socket newSocket = new Socket();
        try {
            newSocket.connect(new InetSocketAddress(targetHost, port), CONNECT_TIMEOUT_MS);
        } catch (IOException e) {
            closeQuietly(newSocket);
            throw e;
        }

        // Lưu tham chiếu Socket và tạo 2 luồng đọc/ghi văn bản UTF-8.
        this.socket = newSocket;
        this.host = targetHost;
        this.port = port;
        this.in = new BufferedReader(new InputStreamReader(newSocket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new PrintWriter(new OutputStreamWriter(newSocket.getOutputStream(), StandardCharsets.UTF_8), true);
        this.clientName = null;
        this.joinApproved = false;
        this.joinDenyReason = null;
        this.intentionalDisconnect = false;
        this.connected = true;

        // Khởi động luồng nền chuyên đọc dữ liệu từ Server gửi xuống.
        Thread thread = new Thread(this::receiveLoop, "client-receiver");
        thread.setDaemon(true);
        this.receiverThread = thread;
        thread.start();

        // Gửi yêu cầu đăng nhập; kết quả được chờ ở login().
        try {
            sendLine(initialLine);
        } catch (IOException e) {
            intentionalDisconnect = true;
            closeResources();
            connected = false;
            throw e;
        }
    }

    /**
     * Chờ Server trả lời {@code JOIN_OK} hoặc {@code JOIN_DENY}.
     *
     * @param timeoutMs thời gian chờ tối đa tính bằng mili giây
     * @return {@code true} nếu Server chấp nhận
     * @throws IOException nếu luồng đang chờ bị ngắt
     */
    private boolean awaitJoinDecision(long timeoutMs) throws IOException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        synchronized (joinLock) {
            while (!joinApproved && joinDenyReason == null) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    return false;
                }
                try {
                    joinLock.wait(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Đã bị ngắt khi chờ Server chấp nhận kết nối.");
                }
            }
            return joinApproved;
        }
    }

    /**
     * Vòng lặp nhận dữ liệu, chạy trên luồng nền "client-receiver".
     */
    private void receiveLoop() {
        String reason = "Server đã đóng kết nối.";
        // Giữ tham chiếu cục bộ: disconnect() có thể đặt field in = null từ luồng khác.
        BufferedReader reader = this.in;
        if (reader == null) {
            return;
        }
        // Bỏ dữ liệu ghép dở của lần kết nối trước (nếu có).
        groupListBuffer.clear();
        groupRequestBuffer.clear();
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                handleIncomingLine(line);
            }
        } catch (IOException e) {
            reason = "Lỗi khi nhận dữ liệu: " + e.getMessage();
        } finally {
            // Đánh thức connect() nếu nó đang chờ duyệt trước khi đóng tài nguyên,
            // tránh trường hợp connect() giữ khóa đối tượng trong lúc chờ.
            boolean waitingForJoin;
            synchronized (joinLock) {
                waitingForJoin = !joinApproved && joinDenyReason == null;
                if (waitingForJoin) {
                    joinDenyReason = intentionalDisconnect
                            ? "Đã hủy yêu cầu kết nối."
                            : reason;
                }
                joinLock.notifyAll();
            }
            boolean unexpected = !intentionalDisconnect && !waitingForJoin;
            closeResources();
            connected = false;
            if (unexpected) {
                listener.onConnectionLost(reason);
            }
        }
    }

    /**
     * Phân tích một dòng giao thức nhận từ server và gọi callback tương ứng.
     */
    private void handleIncomingLine(String line) {
        if (line == null || line.trim().isEmpty()) {
            return;
        }

        // Phân loại gói tin từ Server theo tiền tố trước dấu '|' và đẩy callback lên giao diện.
        String type = Protocol.typeOf(line);
        switch (type) {
            // Tin nhắn chữ và hình ảnh phòng chung
            case Protocol.TYPE_CHAT -> {
                String[] parts = Protocol.fields(line);
                if (parts.length >= 3) {
                    listener.onChatMessage(parts[1], parts[2]);
                } else if (parts.length == 2) {
                    // Dòng MSG thiếu tên người gửi: vẫn hiển thị để không mất tin.
                    listener.onChatMessage("Server", parts[1]);
                }
            }
            case Protocol.TYPE_IMAGE -> {
                String[] parts = Protocol.fields(line, 4);
                if (parts.length >= 4) {
                    byte[] bytes = decodeImageQuietly(parts[3]);
                    if (bytes != null) {
                        listener.onChatImage(parts[1], parts[2], bytes);
                    }
                }
            }
            // Kết quả đăng nhập thành công/thất bại -> đánh thức luồng đang chờ ở login()
            case Protocol.TYPE_JOIN_OK -> {
                String name = Protocol.payload(line).trim();
                if (!name.isEmpty()) {
                    clientName = name;
                }
                synchronized (joinLock) {
                    joinApproved = true;
                    joinLock.notifyAll();
                }
                if (clientName != null) {
                    listener.onNameAssigned(clientName);
                }
            }
            case Protocol.TYPE_JOIN_DENY -> {
                String reason = Protocol.payload(line).trim();
                joinDenyReason = reason.isEmpty()
                        ? "Server đã từ chối yêu cầu kết nối."
                        : reason;
                // Bị từ chối là kết thúc có chủ đích: không báo "mất kết nối".
                intentionalDisconnect = true;
                synchronized (joinLock) {
                    joinLock.notifyAll();
                }
            }
            case Protocol.TYPE_NAME -> {
                String name = Protocol.payload(line).trim();
                if (!name.isEmpty()) {
                    clientName = name;
                    listener.onNameAssigned(name);
                }
            }
            case Protocol.TYPE_SYSTEM -> listener.onSystemMessage(Protocol.payload(line));
            case Protocol.TYPE_USERS ->
                    listener.onUserList(Protocol.parseNameList(Protocol.payload(line)));
            case Protocol.TYPE_PRIVATE -> {
                String[] parts = Protocol.fields(line, 4);
                if (parts.length >= 4) {
                    listener.onPrivateMessage(parts[1], parts[2], parts[3]);
                } else if (parts.length == 3) {
                    listener.onPrivateMessage(parts[1], "", parts[2]);
                } else {
                    listener.onSystemMessage("Dòng PRIV không hợp lệ: " + line);
                }
            }
            case Protocol.TYPE_PRIVATE_IMAGE -> {
                String[] parts = Protocol.fields(line, 5);
                if (parts.length >= 5) {
                    byte[] bytes = decodeImageQuietly(parts[4]);
                    if (bytes != null) {
                        listener.onPrivateImage(parts[1], parts[2], parts[3], bytes);
                    }
                }
            }
            case Protocol.TYPE_GROUP -> {
                String[] parts = Protocol.fields(line);
                if (parts.length >= 3 && !parts[1].trim().isEmpty()) {
                    listener.onGroupCreated(parts[1].trim(), Protocol.parseNameList(parts[2]));
                } else {
                    listener.onSystemMessage("Dòng GROUP không hợp lệ: " + line);
                }
            }
            case Protocol.TYPE_GROUP_MESSAGE -> {
                String[] parts = Protocol.fields(line, 4);
                if (parts.length >= 4) {
                    listener.onGroupMessage(parts[1], parts[2], parts[3]);
                } else {
                    listener.onSystemMessage("Dòng GMSG không hợp lệ: " + line);
                }
            }
            case Protocol.TYPE_GROUP_IMAGE -> {
                String[] parts = Protocol.fields(line, 5);
                if (parts.length >= 5) {
                    byte[] bytes = decodeImageQuietly(parts[4]);
                    if (bytes != null) {
                        listener.onGroupImage(parts[1], parts[2], parts[3], bytes);
                    }
                }
            }
            case Protocol.TYPE_GROUP_LEFT -> {
                String[] parts = Protocol.fields(line, 4);
                if (parts.length >= 4) {
                    listener.onGroupMemberLeft(parts[1], parts[2], parts[3]);
                } else {
                    listener.onSystemMessage("Dòng GLEFT không hợp lệ: " + line);
                }
            }
            case Protocol.TYPE_GROUP_DELETE -> {
                String[] parts = Protocol.fields(line, 3);
                if (parts.length >= 2 && !parts[1].trim().isEmpty()) {
                    String reason = (parts.length >= 3) ? parts[2] : "";
                    listener.onGroupDeleted(parts[1].trim(), reason);
                } else {
                    listener.onSystemMessage("Dòng GDEL không hợp lệ: " + line);
                }
            }
            case Protocol.TYPE_ERROR -> {
                String[] parts = Protocol.fields(line);
                String code = (parts.length >= 2) ? parts[1] : "ERROR";
                String message = (parts.length >= 3) ? parts[2] : Protocol.payload(line);
                listener.onError(code, message);
            }
            case Protocol.TYPE_GROUP_JOIN_RESULT -> {
                String[] parts = Protocol.fields(line, 4);
                if (parts.length >= 4 && !parts[1].trim().isEmpty()) {
                    listener.onGroupJoinResult(parts[1].trim(),
                            "OK".equalsIgnoreCase(parts[2].trim()), parts[3]);
                } else {
                    listener.onSystemMessage("Dòng GJOINRES không hợp lệ: " + line);
                }
            }
            // Ảnh chụp toàn bộ nhóm gồm nhiều dòng GALL liên tiếp, chỉ cập nhật UI khi gặp GALL_END
            case Protocol.TYPE_GROUP_LIST_ITEM -> {
                // GALL|ma-nhom|truong-nhom|ds-thanh-vien|ten-nhom (tên nhóm là trường cuối).
                String[] parts = Protocol.fields(line, 5);
                if (parts.length >= 5 && !parts[1].trim().isEmpty()) {
                    groupListBuffer.add(new GroupSummary(parts[1].trim(), parts[2].trim(),
                            parts[4], Protocol.parseNameList(parts[3])));
                }
            }
            case Protocol.TYPE_GROUP_LIST_END -> {
                List<GroupSummary> snapshot = List.copyOf(groupListBuffer);
                groupListBuffer.clear();
                listener.onGroupList(snapshot);
            }
            // Ảnh chụp danh sách người xin vào nhóm do client này làm trưởng nhóm (GJREQ ... GJREQ_END)
            case Protocol.TYPE_GROUP_REQUESTS_ITEM -> {
                String[] parts = Protocol.fields(line, 3);
                if (parts.length >= 3 && !parts[1].trim().isEmpty()) {
                    groupRequestBuffer.put(parts[1].trim(), Protocol.parseNameList(parts[2]));
                }
            }
            case Protocol.TYPE_GROUP_REQUESTS_END -> {
                Map<String, List<String>> snapshot = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> entry : groupRequestBuffer.entrySet()) {
                    snapshot.put(entry.getKey(), List.copyOf(entry.getValue()));
                }
                groupRequestBuffer.clear();
                listener.onGroupJoinRequests(snapshot);
            }
            default -> {
                // Loại không nhận biết: hiển thị như thông báo hệ thống thay vì bỏ mất dữ liệu.
                listener.onSystemMessage(line);
            }
        }
    }

    /**
     * Gửi một tin nhắn công khai lên server.
     *
     * @param message nội dung tin nhắn (ký tự xuống dòng sẽ được thay bằng dấu cách)
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu nội dung rỗng hoặc quá dài
     */
    public void sendMessage(String message) throws IOException {
        sendLine(Protocol.clientChatMessage(validateMessage(message, "tin nhắn")));
    }

    /**
     * Gửi tin nhắn riêng 1-1 tới một client khác.
     *
     * <p>Server là bên kiểm tra người nhận có tồn tại hay không và gửi bản echo lại
     * cho cả hai bên; client không tự hiển thị nội dung trước khi nhận echo.</p>
     *
     * @param targetName tên người nhận (ví dụ {@code "Client-2"})
     * @param message    nội dung tin nhắn
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu người nhận/nội dung không hợp lệ
     */
    public void sendPrivateMessage(String targetName, String message) throws IOException {
        if (targetName == null || targetName.trim().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn người nhận tin riêng.");
        }
        sendLine(Protocol.privateMessage(targetName.trim(), validateMessage(message, "tin nhắn riêng")));
    }

    /**
     * Gửi hình ảnh tới phòng chung.
     */
    public void sendPublicImage(String fileName, byte[] imageData) throws IOException {
        String encoded = encodeImage(fileName, imageData);
        sendLine(Protocol.imageMessage(fileName, encoded));
    }

    /**
     * Gửi hình ảnh riêng 1-1 tới một client đang online.
     */
    public void sendPrivateImage(String targetName, String fileName, byte[] imageData) throws IOException {
        if (targetName == null || targetName.trim().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn người nhận hình ảnh.");
        }
        String encoded = encodeImage(fileName, imageData);
        sendLine(Protocol.privateImageMessage(targetName.trim(), fileName, encoded));
    }

    /**
     * Gửi hình ảnh tới tất cả thành viên của một nhóm.
     */
    public void sendGroupImage(String groupId, String fileName, byte[] imageData) throws IOException {
        String encoded = encodeImage(fileName, imageData);
        sendLine(Protocol.groupImageMessage(requireGroupId(groupId), fileName, encoded));
    }

    /** Kiểm tra dung lượng ảnh <= 2 MB rồi mã hóa mảng byte sang chuỗi Base64 để gửi qua Socket dòng. */
    private static String encodeImage(String fileName, byte[] imageData) {
        if (imageData == null || imageData.length == 0) {
            throw new IllegalArgumentException("Tệp hình ảnh bị rỗng.");
        }
        if (imageData.length > Protocol.MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("Hình ảnh quá lớn. Dung lượng tối đa là "
                    + (Protocol.MAX_IMAGE_BYTES / (1024 * 1024)) + " MB.");
        }
        return Base64.getEncoder().encodeToString(imageData);
    }

    /** Giải mã chuỗi Base64 nhận từ Server về mảng byte ảnh; trả về null nếu lỗi hoặc quá giới hạn. */
    private static byte[] decodeImageQuietly(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(base64.trim());
            return (decoded.length > 0 && decoded.length <= Protocol.MAX_IMAGE_BYTES) ? decoded : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Yêu cầu tạo nhóm với danh sách thành viên được mời (dùng tên mặc định).
     *
     * @param memberNames tên các thành viên được mời (không gồm chính mình)
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu danh sách không đủ thành viên
     */
    public void createGroup(List<String> memberNames) throws IOException {
        createGroup(memberNames, null);
    }

    /**
     * Yêu cầu tạo nhóm với danh sách thành viên được mời và tên nhóm tùy chọn.
     *
     * <p>Client kiểm tra sơ bộ số thành viên và độ dài tên nhóm; server kiểm tra lại
     * toàn bộ (thành viên tồn tại, đủ số lượng tối thiểu
     * {@link Protocol#MIN_GROUP_MEMBERS}, giới hạn nhóm).</p>
     *
     * @param memberNames tên các thành viên được mời (không gồm chính mình)
     * @param groupName   tên nhóm (có thể {@code null}/rỗng để dùng tên mặc định)
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu danh sách không đủ thành viên hoặc tên quá dài
     */
    public void createGroup(List<String> memberNames, String groupName) throws IOException {
        List<String> cleaned = Protocol.parseNameList(Protocol.joinNames(memberNames));
        if (cleaned.size() + 1 < Protocol.MIN_GROUP_MEMBERS) {
            throw new IllegalArgumentException("Nhóm cần ít nhất " + Protocol.MIN_GROUP_MEMBERS
                    + " thành viên (bạn và " + (Protocol.MIN_GROUP_MEMBERS - 1) + " người khác).");
        }
        String cleanedName = (groupName != null) ? groupName.trim() : "";
        if (cleanedName.length() > Protocol.MAX_GROUP_NAME_LENGTH) {
            throw new IllegalArgumentException("Tên nhóm tối đa "
                    + Protocol.MAX_GROUP_NAME_LENGTH + " ký tự.");
        }
        sendLine(Protocol.groupCreateMessage(cleaned, cleanedName));
    }

    /**
     * Gửi tin nhắn tới tất cả thành viên của một nhóm.
     *
     * @param groupId mã nhóm, ví dụ {@code "G1"}
     * @param message nội dung tin nhắn
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm/nội dung không hợp lệ
     */
    public void sendGroupMessage(String groupId, String message) throws IOException {
        if (groupId == null || groupId.trim().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn nhóm.");
        }
        sendLine(Protocol.groupChatMessage(groupId.trim(), validateMessage(message, "tin nhắn nhóm")));
    }

    /**
     * Yêu cầu rời một nhóm.
     *
     * @param groupId mã nhóm
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm rỗng
     */
    public void leaveGroup(String groupId) throws IOException {
        if (groupId == null || groupId.trim().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn nhóm.");
        }
        sendLine(Protocol.groupLeaveMessage(groupId.trim()));
    }

    /**
     * Yêu cầu server gửi lại danh sách client đang online.
     *
     * @throws IOException nếu chưa kết nối hoặc không gửi được
     */
    public void requestUserList() throws IOException {
        sendLine(Protocol.TYPE_USERS);
    }

    /**
     * Yêu cầu server gửi lại danh sách toàn bộ nhóm hiện có.
     *
     * @throws IOException nếu chưa kết nối hoặc không gửi được
     */
    public void requestGroupList() throws IOException {
        sendLine(Protocol.TYPE_GROUP_LIST_REQUEST);
    }

    /**
     * Gửi yêu cầu tham gia một nhóm; trưởng nhóm của nhóm sẽ duyệt hoặc từ chối.
     *
     * @param groupId mã nhóm, ví dụ {@code "G1"}
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm rỗng
     */
    public void requestJoinGroup(String groupId) throws IOException {
        sendLine(Protocol.groupJoinRequestMessage(requireGroupId(groupId)));
    }

    /**
     * Trưởng nhóm duyệt yêu cầu tham gia nhóm.
     *
     * @param groupId  mã nhóm
     * @param userName tên client đã gửi yêu cầu
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm/tên rỗng
     */
    public void approveGroupJoin(String groupId, String userName) throws IOException {
        sendLine(Protocol.groupApproveMessage(requireGroupId(groupId),
                requireName(userName, "client cần duyệt")));
    }

    /**
     * Trưởng nhóm từ chối yêu cầu tham gia nhóm.
     *
     * @param groupId  mã nhóm
     * @param userName tên client đã gửi yêu cầu
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm/tên rỗng
     */
    public void refuseGroupJoin(String groupId, String userName) throws IOException {
        sendLine(Protocol.groupRefuseMessage(requireGroupId(groupId),
                requireName(userName, "client cần từ chối")));
    }

    /**
     * Trưởng nhóm thêm trực tiếp một client đang online vào nhóm.
     *
     * @param groupId  mã nhóm
     * @param userName tên client cần thêm
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm/tên rỗng
     */
    public void addGroupMember(String groupId, String userName) throws IOException {
        sendLine(Protocol.groupAddMemberMessage(requireGroupId(groupId),
                requireName(userName, "thành viên cần thêm")));
    }

    /**
     * Trưởng nhóm xóa một thành viên khỏi nhóm.
     *
     * @param groupId  mã nhóm
     * @param userName tên thành viên cần xóa
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm/tên rỗng
     */
    public void removeGroupMember(String groupId, String userName) throws IOException {
        sendLine(Protocol.groupKickMemberMessage(requireGroupId(groupId),
                requireName(userName, "thành viên cần xóa")));
    }

    /**
     * Trưởng nhóm đổi tên nhóm.
     *
     * @param groupId mã nhóm
     * @param newName tên mới (tối đa {@link Protocol#MAX_GROUP_NAME_LENGTH} ký tự)
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu tên rỗng hoặc quá dài
     */
    public void renameGroup(String groupId, String newName) throws IOException {
        String id = requireGroupId(groupId);
        String name = requireName(newName, "tên nhóm");
        if (name.length() > Protocol.MAX_GROUP_NAME_LENGTH) {
            throw new IllegalArgumentException("Tên nhóm tối đa "
                    + Protocol.MAX_GROUP_NAME_LENGTH + " ký tự.");
        }
        sendLine(Protocol.groupRenameMessage(id, name));
    }

    /**
     * Trưởng nhóm xóa hẳn nhóm.
     *
     * @param groupId mã nhóm
     * @throws IOException              nếu chưa kết nối hoặc không gửi được
     * @throws IllegalArgumentException nếu mã nhóm rỗng
     */
    public void deleteGroupAsOwner(String groupId) throws IOException {
        sendLine(Protocol.groupDestroyMessage(requireGroupId(groupId)));
    }

    /**
     * @throws IllegalArgumentException nếu mã nhóm rỗng
     */
    private String requireGroupId(String groupId) {
        if (groupId == null || groupId.trim().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn nhóm.");
        }
        return groupId.trim();
    }

    /**
     * @throws IllegalArgumentException nếu tên rỗng
     */
    private String requireName(String name, String label) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Chưa chọn " + label + ".");
        }
        return name.trim();
    }

    private String validateMessage(String message, String label) {
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("Nội dung " + label + " không được để trống.");
        }
        String text = message.replace('\r', ' ').replace('\n', ' ');
        if (text.length() > Protocol.MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Tin nhắn quá dài (" + text.length() + " ký tự). Tối đa "
                    + Protocol.MAX_MESSAGE_LENGTH + " ký tự.");
        }
        return text;
    }

    /**
     * Ghi một dòng giao thức lên socket và kiểm tra lỗi.
     *
     * @param line dòng đã dựng theo {@link Protocol}
     * @throws IOException nếu chưa kết nối hoặc không gửi được
     */
    private void sendLine(String line) throws IOException {
        // Giữ tham chiếu cục bộ để tránh race với disconnect() trên luồng khác.
        PrintWriter writer = this.out;
        if (!connected || writer == null) {
            throw new IOException("Chưa kết nối tới server.");
        }

        // Luôn dùng '\n' để thống nhất ký tự xuống dòng với server.
        writer.print(line + "\n");
        writer.flush();
        if (writer.checkError()) {
            throw new IOException("Không gửi được tin nhắn, kết nối có thể đã bị ngắt.");
        }
    }

    /**
     * Ngắt kết nối chủ động. Callback {@code onConnectionLost} sẽ không được gọi.
     */
    public synchronized void disconnect() {
        intentionalDisconnect = true;
        closeResources();
        connected = false;
        clientName = null;
    }

    public boolean isConnected() {
        return connected;
    }

    /**
     * @return tên định danh do server cấp (ví dụ {@code "Client-1"}), hoặc {@code null}
     *         nếu chưa nhận được
     */
    public String getClientName() {
        return clientName;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    private synchronized void closeResources() {
        try {
            if (socket != null && !socket.isClosed()) {
                // Đóng socket trước để đánh thức luồng đang chờ đọc dữ liệu.
                socket.close();
            }
        } catch (IOException ignored) {
            // Không còn gì để xử lý khi đóng socket.
        }

        if (out != null) {
            out.close();
        }
        try {
            if (in != null) {
                in.close();
            }
        } catch (IOException ignored) {
            // Luồng đọc đã bị đóng theo socket.
        }

        out = null;
        in = null;
        socket = null;
        receiverThread = null;
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Socket chưa được kết nối hoặc đã đóng.
        }
    }
}
