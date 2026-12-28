package minichat_ok.common;

// Các cấu trúc danh sách chuẩn của Java để tách, gom và lọc trùng tên người dùng/thành viên nhóm
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Định nghĩa giao thức văn bản dùng chung cho cả Server và Client (giai đoạn 3).
 *
 * <p>Mỗi khung tin là <b>một dòng</b> mã hóa UTF-8, kết thúc bằng đúng một ký tự
 * {@code '\n'}. Hai bên đều dùng {@link java.io.BufferedReader#readLine()} để đọc
 * nên chấp nhận được cả {@code '\n'} và {@code "\r\n"}; khi gửi luôn dùng
 * {@code line + "\n"} (không dùng {@code println()} để tránh hệ điều hành tự đổi
 * thành {@code "\r\n"}).</p>
 *
 * <p>Các loại dòng:</p>
 * <ul>
 *   <li>{@code MSG|<noi dung>} — Client gửi tin nhắn công khai lên Server.
 *       Server tự gán tên người gửi nên Client không thể giả mạo tên.</li>
 *   <li>{@code MSG|<ten nguoi gui>|<noi dung>} — Server phát tin nhắn công khai
 *       tới mọi Client.</li>
 *   <li>{@code NAME|<ten duoc cap>} — Server thông báo tên định danh cho Client
 *       ngay sau khi kết nối.</li>
 *   <li>{@code SYS|<thong bao>} — Server thông báo hệ thống (tham gia, rời phòng,
 *       server dừng...).</li>
 *   <li>{@code PRIV|nguoi-nhan|noi dung} — Client gửi tin nhắn riêng 1-1.</li>
 *   <li>{@code PRIV|nguoi-gui|nguoi-nhan|noi dung} — Server gửi tin nhắn riêng
 *       cho cả người gửi (echo) và người nhận.</li>
 *   <li>{@code USERS|a,b,c} — Danh sách client đang online do Server gửi xuống;
 *       Client gửi {@code USERS} (không có dữ liệu) để yêu cầu danh sách.</li>
 *   <li>{@code GROUP|ma-nhom|ds-thanh-vien} — Server thông báo nhóm cho thành viên.</li>
 *   <li>{@code GMSG|ma-nhom|noi dung} — Client gửi tin nhắn nhóm; Server gửi xuống
 *       dạng {@code GMSG|ma-nhom|nguoi-gui|noi dung}.</li>
 *   <li>{@code GROUP_CREATE|ds-thanh-vien[|ten-nhom]} — Client yêu cầu tạo nhóm
 *       (tên nhóm là tùy chọn).</li>
 *   <li>{@code GLEAVE|ma-nhom} — Client yêu cầu rời nhóm.</li>
 *   <li>{@code GLEFT|ma-nhom|ten|ly-do} — Server báo một thành viên đã rời nhóm.</li>
 *   <li>{@code GDEL|ma-nhom|ly-do} — Server báo nhóm đã bị xóa (quản trị viên xóa nhóm
 *       hoặc xóa chính client khỏi nhóm); client loại nhóm khỏi danh sách.</li>
 *   <li>{@code ERR|ma-loi|thong-diep} — Server từ chối yêu cầu và gửi mã lỗi.</li>
 * </ul>
 *
 * <p>Dấu {@code '|'} chỉ dùng làm dấu phân cách ở các vị trí cố định. Nội dung tin
 * nhắn <b>được phép chứa</b> dấu {@code '|'}: phía Server lấy nội dung bằng
 * {@link #clientChatText(String)} (mọi thứ sau tiền tố {@code "MSG|"}), phía Client
 * tách bằng {@link #fields(String)} (giới hạn 3 phần tử) hoặc
 * {@link #fields(String, int)} (giới hạn 4 phần tử cho {@code PRIV}/{@code GMSG})
 * nên phần nội dung giữ nguyên các dấu {@code '|'} còn lại.</p>
 *
 * <p>Ký tự xuống dòng trong nội dung bị thay bằng dấu cách để một tin nhắn không
 * bao giờ bị tách thành nhiều dòng giao thức.</p>
 */
public final class Protocol {

    /** Dấu phân cách giữa các trường của một dòng. */
    public static final String SEPARATOR = "|";

    /** Loại dòng cấp tên định danh cho client. */
    public static final String TYPE_NAME = "NAME";

    /** Loại dòng tin nhắn công khai. */
    public static final String TYPE_CHAT = "MSG";

    /** Loại dòng gửi hình ảnh trong phòng chung. */
    public static final String TYPE_IMAGE = "IMG";

    /** Loại dòng thông báo hệ thống. */
    public static final String TYPE_SYSTEM = "SYS";

    /** Loại dòng danh sách client đang online (Server gửi xuống). */
    public static final String TYPE_USERS = "USERS";

    /** Loại dòng tin nhắn riêng giữa hai client. */
    public static final String TYPE_PRIVATE = "PRIV";

    /** Loại dòng gửi hình ảnh riêng 1-1. */
    public static final String TYPE_PRIVATE_IMAGE = "PIMG";

    /** Loại dòng thông tin nhóm (Server gửi xuống khi tạo nhóm). */
    public static final String TYPE_GROUP = "GROUP";

    /** Loại dòng tin nhắn trong nhóm. */
    public static final String TYPE_GROUP_MESSAGE = "GMSG";

    /** Loại dòng gửi hình ảnh trong nhóm. */
    public static final String TYPE_GROUP_IMAGE = "GIMG";

    /** Loại dòng yêu cầu tạo nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_CREATE = "GROUP_CREATE";

    /** Loại dòng yêu cầu rời nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_LEAVE = "GLEAVE";

    /** Loại dòng báo một thành viên đã rời nhóm (Server gửi xuống). */
    public static final String TYPE_GROUP_LEFT = "GLEFT";

    /**
     * Loại dòng báo nhóm đã bị xóa hoặc client bị xóa khỏi nhóm (Server gửi xuống).
     * Client dùng dòng này để loại nhóm khỏi danh sách của mình.
     */
    public static final String TYPE_GROUP_DELETE = "GDEL";

    /** Loại dòng Client yêu cầu tham gia một nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_JOIN = "GJOIN";

    /** Loại dòng Server thông báo kết quả duyệt/từ chối yêu cầu tham gia nhóm. */
    public static final String TYPE_GROUP_JOIN_RESULT = "GJOINRES";

    /**
     * Loại dòng Server gửi một nhóm trong ảnh chụp danh sách toàn bộ nhóm.
     * Các dòng {@code GALL} liên tiếp được đóng lại bằng {@link #TYPE_GROUP_LIST_END}.
     */
    public static final String TYPE_GROUP_LIST_ITEM = "GALL";

    /** Loại dòng kết thúc ảnh chụp danh sách nhóm. */
    public static final String TYPE_GROUP_LIST_END = "GALL_END";

    /** Loại dòng Server gửi danh sách yêu cầu chờ duyệt của một nhóm cho trưởng nhóm. */
    public static final String TYPE_GROUP_REQUESTS_ITEM = "GJREQ";

    /** Loại dòng kết thúc ảnh chụp danh sách yêu cầu chờ duyệt. */
    public static final String TYPE_GROUP_REQUESTS_END = "GJREQ_END";

    /** Loại dòng yêu cầu danh sách nhóm hiện có (Client gửi lên, giống {@code USERS}). */
    public static final String TYPE_GROUP_LIST_REQUEST = "GROUPS";

    /** Loại dòng trưởng nhóm duyệt một yêu cầu tham gia (Client gửi lên). */
    public static final String TYPE_GROUP_APPROVE = "GAPPROVE";

    /** Loại dòng trưởng nhóm từ chối một yêu cầu tham gia (Client gửi lên). */
    public static final String TYPE_GROUP_REFUSE = "GREFUSE";

    /** Loại dòng trưởng nhóm thêm trực tiếp một client vào nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_ADD_MEMBER = "GADD";

    /** Loại dòng trưởng nhóm xóa một thành viên khỏi nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_KICK_MEMBER = "GKICK";

    /** Loại dòng trưởng nhóm đổi tên nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_RENAME = "GRENAME";

    /** Loại dòng trưởng nhóm xóa hẳn nhóm (Client gửi lên). */
    public static final String TYPE_GROUP_DESTROY = "GDELETE";

    /** Loại dòng báo lỗi/yêu cầu bị từ chối. */
    public static final String TYPE_ERROR = "ERR";

    /** Loại dòng yêu cầu tham gia phòng chat (Client gửi lên ngay sau khi mở TCP). */
    public static final String TYPE_JOIN = "JOIN";

    /** Loại dòng yêu cầu đăng nhập bằng tài khoản (Client gửi lên ngay sau khi mở TCP). */
    public static final String TYPE_LOGIN = "LOGIN";

    /** Loại dòng yêu cầu đăng ký tài khoản mới (Client gửi lên). */
    public static final String TYPE_REGISTER = "REGISTER";

    /** Loại dòng Server báo đăng ký tài khoản thành công. */
    public static final String TYPE_REGISTER_OK = "REGISTER_OK";

    /** Loại dòng Server báo đăng ký tài khoản thất bại, kèm lý do. */
    public static final String TYPE_REGISTER_FAIL = "REGISTER_FAIL";

    /** Loại dòng Server chấp nhận yêu cầu tham gia, kèm tên định danh được cấp. */
    public static final String TYPE_JOIN_OK = "JOIN_OK";

    /** Loại dòng Server từ chối yêu cầu tham gia, kèm lý do. */
    public static final String TYPE_JOIN_DENY = "JOIN_DENY";

    /** Độ dài tối thiểu/tối đa của tên đăng nhập và mật khẩu. */
    public static final int MIN_USERNAME_LENGTH = 3;
    public static final int MAX_USERNAME_LENGTH = 20;
    public static final int MIN_PASSWORD_LENGTH = 3;
    public static final int MAX_PASSWORD_LENGTH = 40;

    /** Số thành viên tối thiểu của một nhóm <b>tại thời điểm tạo</b>. */
    public static final int MIN_GROUP_MEMBERS = 3;

    /** Mã lỗi: không tìm thấy người nhận. */
    public static final String ERROR_TARGET_NOT_FOUND = "TARGET_NOT_FOUND";

    /** Mã lỗi: chọn chính mình làm người nhận. */
    public static final String ERROR_SELF_TARGET = "SELF_TARGET";

    /** Mã lỗi: thành viên nhóm không tồn tại/không online. */
    public static final String ERROR_UNKNOWN_MEMBER = "UNKNOWN_MEMBER";

    /** Mã lỗi: nhóm không đủ số thành viên tối thiểu khi tạo. */
    public static final String ERROR_GROUP_TOO_SMALL = "GROUP_TOO_SMALL";

    /** Mã lỗi: nhóm quá nhiều thành viên. */
    public static final String ERROR_GROUP_TOO_LARGE = "GROUP_TOO_LARGE";

    /** Mã lỗi: nhóm không tồn tại. */
    public static final String ERROR_GROUP_NOT_FOUND = "GROUP_NOT_FOUND";

    /** Mã lỗi: người gửi không phải thành viên nhóm. */
    public static final String ERROR_NOT_MEMBER = "NOT_MEMBER";

    /** Mã lỗi: một client tham gia quá nhiều nhóm. */
    public static final String ERROR_TOO_MANY_GROUPS = "TOO_MANY_GROUPS";

    /** Mã lỗi: tin nhắn quá dài. */
    public static final String ERROR_MESSAGE_TOO_LONG = "MESSAGE_TOO_LONG";

    /** Mã lỗi: dòng giao thức không hợp lệ. */
    public static final String ERROR_BAD_REQUEST = "BAD_REQUEST";

    /** Mã lỗi: quản trị viên Server chủ động ngắt kết nối của client. */
    public static final String ERROR_KICKED = "KICKED";

    /** Mã lỗi: client không phải trưởng nhóm nên không được quản lý nhóm. */
    public static final String ERROR_NOT_OWNER = "NOT_OWNER";

    /** Mã lỗi: client đã là thành viên của nhóm. */
    public static final String ERROR_ALREADY_MEMBER = "ALREADY_MEMBER";

    /** Mã lỗi: yêu cầu tham gia nhóm đang chờ trưởng nhóm duyệt. */
    public static final String ERROR_JOIN_PENDING = "JOIN_PENDING";

    /** Mã lỗi: không có yêu cầu tham gia nhóm tương ứng để duyệt/từ chối. */
    public static final String ERROR_NO_JOIN_REQUEST = "NO_JOIN_REQUEST";

    /** Độ dài tối đa của tên nhóm (ký tự), cả Server và Client đều kiểm tra. */
    public static final int MAX_GROUP_NAME_LENGTH = 40;

    /** Độ dài tối đa của nội dung một tin nhắn (ký tự). */
    public static final int MAX_MESSAGE_LENGTH = 4000;

    /** Dung lượng tối đa của một hình ảnh gửi qua socket (2 MB). */
    public static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;

    /** Độ dài tối đa của tên tệp hình ảnh. */
    public static final int MAX_IMAGE_NAME_LENGTH = 100;

    private Protocol() {
        // Lớp tiện ích: không cho phép khởi tạo.
    }

    /**
     * Tạo dòng thông báo tên định danh do Server cấp.
     *
     * @param clientName tên do Server cấp, ví dụ {@code "Client-1"}
     * @return dòng dạng {@code NAME|Client-1}
     */
    public static String nameMessage(String clientName) {
        return TYPE_NAME + SEPARATOR + sanitize(clientName);
    }

    /**
     * Tạo dòng tin nhắn công khai phía Client gửi lên Server.
     *
     * @param text nội dung tin nhắn
     * @return dòng dạng {@code MSG|Xin chào}
     */
    public static String clientChatMessage(String text) {
        return TYPE_CHAT + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng tin nhắn công khai phía Server phát xuống Client.
     *
     * @param senderName tên người gửi do Server quản lý
     * @param text       nội dung tin nhắn
     * @return dòng dạng {@code MSG|Client-1|Xin chào}
     */
    public static String serverChatMessage(String senderName, String text) {
        return TYPE_CHAT + SEPARATOR + sanitize(senderName) + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng thông báo hệ thống.
     *
     * @param text nội dung thông báo
     * @return dòng dạng {@code SYS|Client-2 đã tham gia phòng chat.}
     */
    public static String systemMessage(String text) {
        return TYPE_SYSTEM + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng danh sách client đang online.
     *
     * @param names tên các client, theo thứ tự tham gia
     * @return dòng dạng {@code USERS|Client-1,Client-2}
     */
    public static String userListMessage(Collection<String> names) {
        return TYPE_USERS + SEPARATOR + joinNames(names);
    }

    /**
     * Tạo dòng yêu cầu gửi tin nhắn riêng (Client gửi lên Server).
     *
     * @param targetName tên người nhận
     * @param text       nội dung tin nhắn
     * @return dòng dạng {@code PRIV|Client-2|Xin chào}
     */
    public static String privateMessage(String targetName, String text) {
        return TYPE_PRIVATE + SEPARATOR + sanitize(targetName) + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng tin nhắn riêng phía Server gửi xuống.
     *
     * <p>Server gửi cùng một dòng cho cả người gửi (echo) và người nhận để hai bên
     * thấy nội dung giống nhau.</p>
     *
     * @param senderName tên người gửi do Server quản lý
     * @param targetName tên người nhận
     * @param text       nội dung tin nhắn
     * @return dòng dạng {@code PRIV|Client-1|Client-2|Xin chào}
     */
    public static String serverPrivateMessage(String senderName, String targetName, String text) {
        return TYPE_PRIVATE + SEPARATOR + sanitize(senderName) + SEPARATOR
                + sanitize(targetName) + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng gửi hình ảnh trong phòng chung (Client gửi lên Server).
     *
     * @param fileName tên tệp ảnh
     * @param base64   dữ liệu ảnh mã hóa Base64
     * @return dòng dạng {@code IMG|anh.png|<base64>}
     */
    public static String imageMessage(String fileName, String base64) {
        return TYPE_IMAGE + SEPARATOR + sanitizeFileName(fileName) + SEPARATOR + sanitize(base64);
    }

    /**
     * Tạo dòng hình ảnh phòng chung phía Server phát xuống tất cả client.
     */
    public static String serverImageMessage(String senderName, String fileName, String base64) {
        return TYPE_IMAGE + SEPARATOR + sanitize(senderName) + SEPARATOR
                + sanitizeFileName(fileName) + SEPARATOR + sanitize(base64);
    }

    /**
     * Tạo dòng gửi hình ảnh riêng 1-1 (Client gửi lên Server).
     */
    public static String privateImageMessage(String targetName, String fileName, String base64) {
        return TYPE_PRIVATE_IMAGE + SEPARATOR + sanitize(targetName) + SEPARATOR
                + sanitizeFileName(fileName) + SEPARATOR + sanitize(base64);
    }

    /**
     * Tạo dòng hình ảnh riêng phía Server gửi xuống cho người gửi và người nhận.
     */
    public static String serverPrivateImageMessage(String senderName, String targetName,
            String fileName, String base64) {
        return TYPE_PRIVATE_IMAGE + SEPARATOR + sanitize(senderName) + SEPARATOR
                + sanitize(targetName) + SEPARATOR + sanitizeFileName(fileName)
                + SEPARATOR + sanitize(base64);
    }

    /**
     * Tạo dòng gửi hình ảnh trong nhóm (Client gửi lên Server).
     */
    public static String groupImageMessage(String groupId, String fileName, String base64) {
        return TYPE_GROUP_IMAGE + SEPARATOR + sanitize(groupId) + SEPARATOR
                + sanitizeFileName(fileName) + SEPARATOR + sanitize(base64);
    }

    /**
     * Tạo dòng hình ảnh nhóm phía Server gửi xuống cho các thành viên nhóm.
     */
    public static String serverGroupImageMessage(String groupId, String senderName,
            String fileName, String base64) {
        return TYPE_GROUP_IMAGE + SEPARATOR + sanitize(groupId) + SEPARATOR
                + sanitize(senderName) + SEPARATOR + sanitizeFileName(fileName)
                + SEPARATOR + sanitize(base64);
    }

    /**
     * Làm sạch tên tệp ảnh để không chứa dấu phân cách giao thức hay ký tự đường dẫn.
     */
    public static String sanitizeFileName(String fileName) {
        String cleaned = sanitize(fileName).replace('|', '_').replace('/', '_').replace('\\', '_').trim();
        if (cleaned.isEmpty()) {
            return "image.png";
        }
        if (cleaned.length() > MAX_IMAGE_NAME_LENGTH) {
            return cleaned.substring(0, MAX_IMAGE_NAME_LENGTH);
        }
        return cleaned;
    }

    /**
     * Tạo dòng yêu cầu tạo nhóm (Client gửi lên Server, dùng tên mặc định).
     *
     * @param memberNames tên các thành viên được mời (không gồm người tạo)
     * @return dòng dạng {@code GROUP_CREATE|Client-2,Client-3}
     */
    public static String groupCreateMessage(Collection<String> memberNames) {
        return groupCreateMessage(memberNames, null);
    }

    /**
     * Tạo dòng yêu cầu tạo nhóm kèm tên nhóm tùy chọn (Client gửi lên Server).
     *
     * @param memberNames tên các thành viên được mời (không gồm người tạo)
     * @param groupName   tên nhóm (có thể {@code null}/rỗng để Server đặt tên mặc định)
     * @return dòng dạng {@code GROUP_CREATE|Client-2,Client-3} hoặc
     *         {@code GROUP_CREATE|Client-2,Client-3|Tên nhóm}
     */
    public static String groupCreateMessage(Collection<String> memberNames, String groupName) {
        String base = TYPE_GROUP_CREATE + SEPARATOR + joinNames(memberNames);
        String trimmedName = (groupName != null) ? sanitize(groupName).trim() : "";
        if (trimmedName.isEmpty()) {
            return base;
        }
        return base + SEPARATOR + trimmedName;
    }

    /**
     * Tạo dòng thông tin nhóm phía Server gửi xuống các thành viên.
     *
     * @param groupId     mã nhóm, ví dụ {@code "G1"}
     * @param memberNames danh sách thành viên (gồm cả người tạo)
     * @return dòng dạng {@code GROUP|G1|Client-1,Client-2,Client-3}
     */
    public static String groupInfoMessage(String groupId, Collection<String> memberNames) {
        return TYPE_GROUP + SEPARATOR + sanitize(groupId) + SEPARATOR + joinNames(memberNames);
    }

    /**
     * Tạo dòng yêu cầu gửi tin nhắn nhóm (Client gửi lên Server).
     *
     * @param groupId mã nhóm
     * @param text    nội dung tin nhắn
     * @return dòng dạng {@code GMSG|G1|Họp lúc 8h}
     */
    public static String groupChatMessage(String groupId, String text) {
        return TYPE_GROUP_MESSAGE + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng tin nhắn nhóm phía Server gửi xuống các thành viên.
     *
     * @param groupId    mã nhóm
     * @param senderName tên người gửi do Server quản lý
     * @param text       nội dung tin nhắn
     * @return dòng dạng {@code GMSG|G1|Client-1|Họp lúc 8h}
     */
    public static String serverGroupMessage(String groupId, String senderName, String text) {
        return TYPE_GROUP_MESSAGE + SEPARATOR + sanitize(groupId) + SEPARATOR
                + sanitize(senderName) + SEPARATOR + sanitize(text);
    }

    /**
     * Tạo dòng yêu cầu rời nhóm (Client gửi lên Server).
     *
     * @param groupId mã nhóm
     * @return dòng dạng {@code GLEAVE|G1}
     */
    public static String groupLeaveMessage(String groupId) {
        return TYPE_GROUP_LEAVE + SEPARATOR + sanitize(groupId);
    }

    /**
     * Tạo dòng báo một thành viên đã rời nhóm.
     *
     * @param groupId mã nhóm
     * @param name    tên thành viên đã rời
     * @param reason  lý do (ví dụ "đã rời nhóm", "mất kết nối")
     * @return dòng dạng {@code GLEFT|G1|Client-2|đã rời nhóm}
     */
    public static String groupMemberLeftMessage(String groupId, String name, String reason) {
        return TYPE_GROUP_LEFT + SEPARATOR + sanitize(groupId) + SEPARATOR
                + sanitize(name) + SEPARATOR + sanitize(reason);
    }

    /**
     * Tạo dòng báo nhóm đã bị xóa (hoặc client bị xóa khỏi nhóm).
     *
     * @param groupId mã nhóm
     * @param reason  lý do, ví dụ {@code "Nhóm đã bị quản trị viên xóa."}
     * @return dòng dạng {@code GDEL|G1|Nhóm đã bị quản trị viên xóa.}
     */
    public static String groupDeletedMessage(String groupId, String reason) {
        return TYPE_GROUP_DELETE + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(reason);
    }

    /**
     * Tạo dòng yêu cầu tham gia một nhóm (Client gửi lên Server).
     *
     * @param groupId mã nhóm
     * @return dòng dạng {@code GJOIN|G1}
     */
    public static String groupJoinRequestMessage(String groupId) {
        return TYPE_GROUP_JOIN + SEPARATOR + sanitize(groupId);
    }

    /**
     * Tạo dòng thông báo kết quả duyệt/từ chối yêu cầu tham gia nhóm (Server gửi xuống).
     *
     * @param groupId  mã nhóm
     * @param accepted {@code true} nếu trưởng nhóm đã duyệt
     * @param message  thông điệp tiếng Việt cho người dùng
     * @return dòng dạng {@code GJOINRES|G1|OK|Bạn đã được duyệt vào nhóm G1.}
     */
    public static String groupJoinResultMessage(String groupId, boolean accepted, String message) {
        return TYPE_GROUP_JOIN_RESULT + SEPARATOR + sanitize(groupId) + SEPARATOR
                + (accepted ? "OK" : "DENY") + SEPARATOR + sanitize(message);
    }

    /**
     * Tạo một dòng trong ảnh chụp danh sách nhóm.
     *
     * <p>Tên nhóm là trường cuối cùng nên được phép chứa dấu {@code '|'}; phía nhận dùng
     * {@link #fields(String, int)} với {@code limit = 5} để giữ nguyên phần tên.</p>
     *
     * @param groupId     mã nhóm
     * @param owner       tên trưởng nhóm (người tạo nhóm)
     * @param memberNames danh sách thành viên hiện tại
     * @param name        tên hiển thị của nhóm
     * @return dòng dạng {@code GALL|G1|Client-1|Client-1,Client-2|Nhóm của Client-1}
     */
    public static String groupListItemMessage(String groupId, String owner,
                                              Collection<String> memberNames, String name) {
        return TYPE_GROUP_LIST_ITEM + SEPARATOR + sanitize(groupId) + SEPARATOR
                + sanitize(owner) + SEPARATOR + joinNames(memberNames) + SEPARATOR + sanitize(name);
    }

    /**
     * Tạo dòng kết thúc ảnh chụp danh sách nhóm.
     *
     * @return dòng {@code GALL_END}
     */
    public static String groupListEndMessage() {
        return TYPE_GROUP_LIST_END;
    }

    /**
     * Tạo một dòng trong ảnh chụp danh sách yêu cầu chờ duyệt của một nhóm.
     *
     * @param groupId    mã nhóm
     * @param requesters tên các client đang xin vào nhóm
     * @return dòng dạng {@code GJREQ|G1|Client-4,Client-5}
     */
    public static String groupRequestsMessage(String groupId, Collection<String> requesters) {
        return TYPE_GROUP_REQUESTS_ITEM + SEPARATOR + sanitize(groupId) + SEPARATOR
                + joinNames(requesters);
    }

    /**
     * Tạo dòng kết thúc ảnh chụp danh sách yêu cầu chờ duyệt.
     *
     * @return dòng {@code GJREQ_END}
     */
    public static String groupRequestsEndMessage() {
        return TYPE_GROUP_REQUESTS_END;
    }

    /**
     * Tạo dòng trưởng nhóm duyệt yêu cầu tham gia (Client gửi lên).
     *
     * @param groupId    mã nhóm
     * @param clientName tên client đã gửi yêu cầu
     * @return dòng dạng {@code GAPPROVE|G1|Client-4}
     */
    public static String groupApproveMessage(String groupId, String clientName) {
        return TYPE_GROUP_APPROVE + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(clientName);
    }

    /**
     * Tạo dòng trưởng nhóm từ chối yêu cầu tham gia (Client gửi lên).
     *
     * @param groupId    mã nhóm
     * @param clientName tên client đã gửi yêu cầu
     * @return dòng dạng {@code GREFUSE|G1|Client-4}
     */
    public static String groupRefuseMessage(String groupId, String clientName) {
        return TYPE_GROUP_REFUSE + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(clientName);
    }

    /**
     * Tạo dòng trưởng nhóm thêm trực tiếp một client vào nhóm (Client gửi lên).
     *
     * @param groupId    mã nhóm
     * @param memberName tên client cần thêm
     * @return dòng dạng {@code GADD|G1|Client-4}
     */
    public static String groupAddMemberMessage(String groupId, String memberName) {
        return TYPE_GROUP_ADD_MEMBER + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(memberName);
    }

    /**
     * Tạo dòng trưởng nhóm xóa một thành viên khỏi nhóm (Client gửi lên).
     *
     * @param groupId    mã nhóm
     * @param memberName tên thành viên cần xóa
     * @return dòng dạng {@code GKICK|G1|Client-4}
     */
    public static String groupKickMemberMessage(String groupId, String memberName) {
        return TYPE_GROUP_KICK_MEMBER + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(memberName);
    }

    /**
     * Tạo dòng trưởng nhóm đổi tên nhóm (Client gửi lên).
     *
     * <p>Tên nhóm là trường cuối cùng nên được phép chứa dấu {@code '|'}.</p>
     *
     * @param groupId mã nhóm
     * @param newName tên mới
     * @return dòng dạng {@code GRENAME|G1|Nhóm dự án}
     */
    public static String groupRenameMessage(String groupId, String newName) {
        return TYPE_GROUP_RENAME + SEPARATOR + sanitize(groupId) + SEPARATOR + sanitize(newName);
    }

    /**
     * Tạo dòng trưởng nhóm xóa hẳn nhóm (Client gửi lên).
     *
     * @param groupId mã nhóm
     * @return dòng dạng {@code GDELETE|G1}
     */
    public static String groupDestroyMessage(String groupId) {
        return TYPE_GROUP_DESTROY + SEPARATOR + sanitize(groupId);
    }

    /**
     * Tạo dòng báo lỗi/yêu cầu bị từ chối.
     *
     * @param code    mã lỗi, ví dụ {@link #ERROR_TARGET_NOT_FOUND}
     * @param message thông điệp tiếng Việt dễ hiểu cho người dùng
     * @return dòng dạng {@code ERR|TARGET_NOT_FOUND|Không tìm thấy người nhận Client-9}
     */
    public static String errorMessage(String code, String message) {
        return TYPE_ERROR + SEPARATOR + sanitize(code) + SEPARATOR + sanitize(message);
    }

    /**
     * Tạo dòng yêu cầu tham gia phòng chat (Client gửi lên).
     *
     * <p>Dòng này không có dữ liệu nên không kèm dấu phân cách: {@code JOIN}.</p>
     *
     * @return dòng {@code JOIN}
     */
    public static String joinRequestMessage() {
        return TYPE_JOIN;
    }

    /**
     * Tạo dòng Server chấp nhận yêu cầu tham gia.
     *
     * @param clientName tên định danh do Server cấp
     * @return dòng dạng {@code JOIN_OK|Client-1}
     */
    public static String joinOkMessage(String clientName) {
        return TYPE_JOIN_OK + SEPARATOR + sanitize(clientName);
    }

    /**
     * Tạo dòng Server từ chối yêu cầu tham gia.
     *
     * @param reason lý do từ chối, ví dụ {@code "Quản trị viên đã từ chối."}
     * @return dòng dạng {@code JOIN_DENY|Quản trị viên đã từ chối.}
     */
    public static String joinDenyMessage(String reason) {
        return TYPE_JOIN_DENY + SEPARATOR + sanitize(reason);
    }

    /**
     * Tạo dòng yêu cầu đăng nhập (Client gửi lên Server).
     *
     * @param username tên đăng nhập
     * @param password mật khẩu
     * @return dòng dạng {@code LOGIN|user1|123456}
     */
    public static String loginMessage(String username, String password) {
        return TYPE_LOGIN + SEPARATOR + sanitize(username) + SEPARATOR + sanitize(password);
    }

    /**
     * Tạo dòng yêu cầu đăng ký tài khoản mới (Client gửi lên Server).
     *
     * @param username tên đăng nhập
     * @param password mật khẩu
     * @return dòng dạng {@code REGISTER|user2|123456}
     */
    public static String registerMessage(String username, String password) {
        return TYPE_REGISTER + SEPARATOR + sanitize(username) + SEPARATOR + sanitize(password);
    }

    /**
     * Tạo dòng thông báo đăng ký thành công (Server trả về Client).
     *
     * @param message nội dung thông báo
     * @return dòng dạng {@code REGISTER_OK|Đăng ký thành công.}
     */
    public static String registerOkMessage(String message) {
        return TYPE_REGISTER_OK + SEPARATOR + sanitize(message);
    }

    /**
     * Tạo dòng thông báo đăng ký thất bại (Server trả về Client).
     *
     * @param reason lý do từ chối
     * @return dòng dạng {@code REGISTER_FAIL|Tên đăng nhập đã tồn tại.}
     */
    public static String registerFailMessage(String reason) {
        return TYPE_REGISTER_FAIL + SEPARATOR + sanitize(reason);
    }

    /**
     * Lấy loại của một dòng (phần trước dấu {@code '|'} đầu tiên).
     *
     * @param line dòng nhận được, có thể {@code null}
     * @return loại dòng ({@code NAME}, {@code MSG}, {@code SYS}...) hoặc chuỗi rỗng
     */
    public static String typeOf(String line) {
        if (line == null) {
            return "";
        }
        int index = line.indexOf(SEPARATOR);
        String type = (index >= 0) ? line.substring(0, index) : line;
        return type.trim();
    }

    /**
     * Kiểm tra một dòng có thuộc loại cho trước hay không.
     *
     * @param line dòng cần kiểm tra
     * @param type loại mong muốn, ví dụ {@link #TYPE_CHAT}
     * @return {@code true} nếu khớp
     */
    public static boolean isType(String line, String type) {
        return typeOf(line).equals(type);
    }

    /**
     * Lấy toàn bộ phần sau dấu {@code '|'} đầu tiên.
     *
     * <p>Dùng cho {@code NAME} và {@code SYS}. Với {@code MSG} phía Client gửi lên,
     * đây cũng chính là nội dung tin nhắn (giữ nguyên dấu {@code '|'} bên trong).</p>
     *
     * @param line dòng nhận được, có thể {@code null}
     * @return phần sau dấu phân cách đầu tiên, hoặc chuỗi rỗng nếu không có
     */
    public static String payload(String line) {
        if (line == null) {
            return "";
        }
        int index = line.indexOf(SEPARATOR);
        return (index >= 0) ? line.substring(index + 1) : "";
    }

    /**
     * Lấy nội dung tin nhắn từ dòng {@code MSG|<noi dung>} do Client gửi lên.
     *
     * <p>Khác với {@link #fields(String)}: nội dung được giữ nguyên, kể cả khi có
     * chứa dấu {@code '|'}.</p>
     *
     * @param line dòng nhận được từ client
     * @return nội dung tin nhắn (có thể rỗng nếu dòng không đúng định dạng)
     */
    public static String clientChatText(String line) {
        return payload(line);
    }

    /**
     * Tách một dòng thành tối đa 3 trường theo dấu {@code '|'}.
     *
     * <p>Dùng cho các dòng Server gửi xuống: {@code MSG|sender|noi dung} cho kết quả
     * {@code [MSG, sender, noi dung]}, phần nội dung giữ nguyên mọi dấu {@code '|'}.</p>
     *
     * @param line dòng cần tách, có thể {@code null}
     * @return mảng trường; mảng rỗng nếu {@code line} là {@code null}
     */
    public static String[] fields(String line) {
        if (line == null) {
            return new String[0];
        }
        return line.split("\\|", 3);
    }

    /**
     * Tách một dòng thành tối đa {@code limit} trường theo dấu {@code '|'}.
     *
     * <p>Dùng cho các dòng có nhiều trường cố định như {@code PRIV|sender|target|noi dung}
     * (limit = 4) hay {@code GMSG|gid|sender|noi dung} (limit = 4): trường cuối cùng
     * giữ nguyên mọi dấu {@code '|'} còn lại của nội dung.</p>
     *
     * @param line  dòng cần tách, có thể {@code null}
     * @param limit số trường tối đa (phải &gt; 0)
     * @return mảng trường; mảng rỗng nếu {@code line} là {@code null}
     * @throws IllegalArgumentException nếu {@code limit} không dương
     */
    public static String[] fields(String line, int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit phải lớn hơn 0");
        }
        if (line == null) {
            return new String[0];
        }
        // Tham số limit giúp phần cuối cùng (nội dung tin nhắn/tên nhóm) không bị cắt nếu chứa dấu '|'.
        return line.split("\\|", limit);
    }

    /**
     * Nối danh sách tên thành một chuỗi phân tách bằng dấu phẩy.
     *
     * @param names danh sách tên, có thể {@code null}
     * @return chuỗi dạng {@code Client-1,Client-2} (bỏ qua phần tử rỗng)
     */
    public static String joinNames(Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(name.trim());
        }
        return builder.toString();
    }

    /**
     * Phân tích danh sách tên phân tách bằng dấu phẩy (giữ thứ tự, bỏ trùng lặp).
     *
     * @param csv chuỗi dạng {@code Client-2,Client-3}, có thể {@code null}
     * @return danh sách tên; rỗng nếu không có tên hợp lệ
     */
    public static List<String> parseNameList(String csv) {
        List<String> result = new ArrayList<>();
        if (csv == null || csv.trim().isEmpty()) {
            return result;
        }
        // LinkedHashSet vừa loại tên trùng vừa giữ đúng thứ tự ban đầu.
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String part : csv.split(",")) {
            String name = part.trim();
            if (!name.isEmpty()) {
                unique.add(name);
            }
        }
        result.addAll(unique);
        return result;
    }

    /**
     * Loại bỏ ký tự xuống dòng khỏi nội dung để không phá vỡ khung tin theo dòng.
     */
    private static String sanitize(String text) {
        if (text == null) {
            return "";
        }
        // Giao thức phân tách từng gói tin bằng '\n', nên mọi '\r' hoặc '\n' bên trong phải thay bằng dấu cách.
        return text.replace('\r', ' ').replace('\n', ' ');
    }
}
