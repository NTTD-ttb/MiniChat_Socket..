package minichat_ok.server;

// Đọc/ghi văn bản theo từng dòng vào tệp (BufferedReader, BufferedWriter) và xử lý lỗi vào/ra (IOException)
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
// Bảng mã UTF-8 để giữ nguyên dấu tiếng Việt khi đọc/ghi tệp
import java.nio.charset.StandardCharsets;
// Làm việc với đường dẫn và tệp hiện đại trong JDK (tạo tệp, tạo thư mục data/, ghi nối thêm dòng mới)
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
// Map lưu cặp (tài khoản -> mật khẩu) trong bộ nhớ RAM để tra cứu nhanh
import java.util.LinkedHashMap;
import java.util.Map;

// Hằng số giới hạn độ dài tên đăng nhập và mật khẩu từ lớp Protocol dùng chung
import minichat_ok.common.Protocol;

/**
 * Lưu trữ và xác thực tài khoản người dùng trên tệp văn bản ({@code data/users.txt}).
 *
 * <p>Mỗi dòng trong tệp có dạng {@code username|password}. Mọi thao tác đọc, đăng ký
 * và kiểm tra đăng nhập đều được đồng bộ để an toàn khi nhiều client kết nối cùng lúc.</p>
 */
public final class UserStore {

    private static final Path DEFAULT_USERS_FILE = Path.of("data", "users.txt");

    private final Path filePath;
    private final Map<String, String> accounts = new LinkedHashMap<>();

    public UserStore() {
        this(DEFAULT_USERS_FILE);
    }

    public UserStore(Path filePath) {
        this.filePath = (filePath != null) ? filePath : DEFAULT_USERS_FILE;
        reload();
    }

    /**
     * Nạp lại toàn bộ danh sách tài khoản từ tệp {@code users.txt}.
     */
    public synchronized void reload() {
        accounts.clear();
        try {
            // Đảm bảo thư mục data/ và tệp users.txt đã tồn tại trước khi đọc.
            ensureFileExists();
            try (BufferedReader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    // Bỏ qua dòng trống hoặc dòng chú thích bắt đầu bằng '#'.
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        continue;
                    }
                    // Tách ở dấu '|' đầu tiên: bên trái là username, bên phải là password.
                    int sep = trimmed.indexOf('|');
                    if (sep <= 0) {
                        continue;
                    }
                    String username = trimmed.substring(0, sep).trim();
                    String password = trimmed.substring(sep + 1);
                    if (!username.isEmpty() && !password.isEmpty()) {
                        accounts.put(username, password);
                    }
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Không thể đọc tệp tài khoản " + filePath + ": " + e.getMessage(), e);
        }
    }

    /**
     * Đăng ký tài khoản mới và ghi ngay vào tệp {@code users.txt}.
     *
     * @param rawUsername tên đăng nhập
     * @param rawPassword mật khẩu
     * @return {@code null} nếu thành công, ngược lại là thông điệp lỗi tiếng Việt
     */
    public synchronized String register(String rawUsername, String rawPassword) {
        String username = (rawUsername != null) ? rawUsername.trim() : "";
        String password = (rawPassword != null) ? rawPassword : "";

        // Bước 1: kiểm tra định dạng tên đăng nhập và mật khẩu.
        String userError = validateUsername(username);
        if (userError != null) {
            return userError;
        }
        String passError = validatePassword(password);
        if (passError != null) {
            return passError;
        }

        // Bước 2: chống đăng ký trùng tên (không phân biệt hoa/thường để tránh giả mạo).
        for (String existing : accounts.keySet()) {
            if (existing.equalsIgnoreCase(username)) {
                return "Tên đăng nhập \"" + existing + "\" đã tồn tại.";
            }
        }

        // Bước 3: ghi nối tài khoản mới xuống cuối tệp users.txt để lưu lâu dài.
        try {
            ensureFileExists();
            try (BufferedWriter writer = Files.newBufferedWriter(
                    filePath, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                writer.write(username + "|" + password);
                writer.newLine();
            }
        } catch (IOException e) {
            return "Không thể lưu tài khoản vào tệp: " + e.getMessage();
        }

        // Bước 4: cập nhật ngay vào bộ nhớ RAM để đăng nhập được luôn.
        accounts.put(username, password);
        return null;
    }

    /**
     * Kiểm tra thông tin đăng nhập so với dữ liệu trong {@code users.txt}.
     *
     * @param rawUsername tên đăng nhập
     * @param rawPassword mật khẩu
     * @return {@code null} nếu hợp lệ, ngược lại là thông điệp lỗi tiếng Việt
     */
    public synchronized String authenticate(String rawUsername, String rawPassword) {
        String username = (rawUsername != null) ? rawUsername.trim() : "";
        String password = (rawPassword != null) ? rawPassword : "";

        if (username.isEmpty() || password.isEmpty()) {
            return "Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.";
        }

        // Đối chiếu tài khoản trong Map đã nạp từ users.txt.
        String storedPassword = accounts.get(username);
        if (storedPassword == null) {
            return "Tài khoản \"" + username + "\" chưa được đăng ký.";
        }
        if (!storedPassword.equals(password)) {
            return "Mật khẩu không đúng.";
        }
        return null;
    }

    public synchronized int getAccountCount() {
        return accounts.size();
    }

    public Path getFilePath() {
        return filePath;
    }

    /**
     * Kiểm tra tên đăng nhập hợp lệ (chỉ gồm chữ, số, '_', '.', '-' để tránh
     * xung đột với dấu phân cách giao thức '|' và ',').
     */
    public static String validateUsername(String username) {
        if (username == null || username.isEmpty()) {
            return "Tên đăng nhập không được để trống.";
        }
        if (username.length() < Protocol.MIN_USERNAME_LENGTH
                || username.length() > Protocol.MAX_USERNAME_LENGTH) {
            return "Tên đăng nhập phải dài từ " + Protocol.MIN_USERNAME_LENGTH
                    + " đến " + Protocol.MAX_USERNAME_LENGTH + " ký tự.";
        }
        for (int i = 0; i < username.length(); i++) {
            char ch = username.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '_' || ch == '.' || ch == '-';
            if (!ok) {
                return "Tên đăng nhập chỉ được dùng chữ cái không dấu, số và các ký tự _ . -";
            }
        }
        return null;
    }

    public static String validatePassword(String password) {
        if (password == null || password.isEmpty()) {
            return "Mật khẩu không được để trống.";
        }
        if (password.indexOf('\r') >= 0 || password.indexOf('\n') >= 0) {
            return "Mật khẩu không được chứa ký tự xuống dòng.";
        }
        if (password.length() < Protocol.MIN_PASSWORD_LENGTH
                || password.length() > Protocol.MAX_PASSWORD_LENGTH) {
            return "Mật khẩu phải dài từ " + Protocol.MIN_PASSWORD_LENGTH
                    + " đến " + Protocol.MAX_PASSWORD_LENGTH + " ký tự.";
        }
        return null;
    }

    private void ensureFileExists() throws IOException {
        Path parent = filePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (!Files.exists(filePath)) {
            Files.createFile(filePath);
        }
    }
}
