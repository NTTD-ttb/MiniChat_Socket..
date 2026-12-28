package minichat_ok.ui;

// Bố cục (BorderLayout, GridLayout...), màu sắc, font chữ, vẽ thu nhỏ ảnh (Graphics2D, BufferedImage) và sự kiện chuột/cửa sổ
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
// Đọc/ghi byte tệp ảnh từ ổ đĩa và chuyển đổi mảng byte thành luồng đọc ảnh
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
// Lấy giờ hiện tại để gắn mốc thời gian [HH:mm:ss] cho mỗi tin nhắn
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
// Các cấu trúc dữ liệu lưu danh sách online, lịch sử chat riêng/nhóm, số tin chưa đọc
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// Đọc/kiểm tra định dạng ảnh chuẩn (PNG, JPG, GIF, BMP) có sẵn trong JDK
import javax.imageio.ImageIO;
// Các thành phần giao diện Swing: cửa sổ, hộp thoại chọn/lưu tệp (JFileChooser), ô mật khẩu, khung chat đa định dạng (JTextPane)...
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.WindowConstants;
// Bộ lọc đuôi tệp ảnh trong hộp thoại chọn tệp và các lớp tô màu chữ trong JTextPane (StyledDocument)
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

// Lớp kết nối mạng Socket phía Client, listener nhận sự kiện và dữ liệu/quy ước giao thức dùng chung
import minichat_ok.client.ChatClient;
import minichat_ok.client.ChatClientListener;
import minichat_ok.common.GroupSummary;
import minichat_ok.common.Protocol;

/**
 * Giao diện Swing của phía Client (giai đoạn 3).
 *
 * <p>Ba tab: <b>Phòng chung</b> (broadcast tới mọi client), <b>Chat riêng</b>
 * (1-1, chỉ người gửi và người nhận thấy) và <b>Nhóm</b> (chỉ thành viên nhóm thấy).
 * Việc kết nối và nhận dữ liệu chạy trên luồng nền; mọi cập nhật Swing đều được
 * chuyển về EDT bằng {@link SwingUtilities#invokeLater(Runnable)}.</p>
 */
@SuppressWarnings("this-escape")
public class ClientFrame extends JFrame implements ChatClientListener {

    private static final long serialVersionUID = 1L;
    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 5000;
    private static final int MAX_HISTORY_LINES = 300;
    private static final int THUMB_MAX_WIDTH = 280;
    private static final int THUMB_MAX_HEIGHT = 210;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Color COLOR_OK = UiTheme.SUCCESS_HOVER;
    private static final Color COLOR_ERROR = UiTheme.DANGER;
    private static final Color COLOR_WAIT = UiTheme.WAIT;
    private static final Color COLOR_IDLE = UiTheme.TEXT_MUTED;

    // --- Kết nối / đăng nhập / trạng thái ---
    private final JTextField hostField = new JTextField(DEFAULT_HOST, 12);
    private final JTextField portField = new JTextField(String.valueOf(DEFAULT_PORT), 6);
    private final JTextField usernameField = new JTextField(12);
    private final JPasswordField passwordField = new JPasswordField(12);
    private final JButton loginButton = new JButton("Đăng nhập");
    private final JButton registerButton = new JButton("Đăng ký");
    private final JButton logoutButton = new JButton("Đăng xuất");
    private final JLabel statusLabel = new JLabel("Chưa đăng nhập");
    private final JTabbedPane tabs = new JTabbedPane();

    // --- Tab phòng chung ---
    private final JTextPane chatArea = createChatPane();
    private final JTextField inputField = new JTextField();
    private final JButton imageButton = new JButton("Gửi ảnh");
    private final JButton sendButton = new JButton("Gửi");

    // --- Tab chat riêng ---
    private final DefaultListModel<String> onlineModel = new DefaultListModel<>();
    private final JList<String> onlineList = new JList<>(onlineModel);
    private final JLabel privateHeader = new JLabel("Chọn một client ở danh sách bên trái");
    private final JTextPane privateArea = createChatPane();
    private final JTextField privateInput = new JTextField();
    private final JButton privateImageButton = new JButton("Gửi ảnh");
    private final JButton privateSendButton = new JButton("Gửi riêng");
    private final transient Map<String, List<ChatEntry>> privateHistory = new LinkedHashMap<>();
    private final transient Map<String, Integer> privateUnread = new LinkedHashMap<>();
    private final transient Set<String> onlineUsers = new LinkedHashSet<>();
    private String currentPrivateTarget;

    // --- Tab nhóm ---
    private final DefaultListModel<GroupItem> groupModel = new DefaultListModel<>();
    private final JList<GroupItem> groupList = new JList<>(groupModel);
    private final DefaultListModel<GroupItem> allGroupModel = new DefaultListModel<>();
    private final JList<GroupItem> allGroupList = new JList<>(allGroupModel);
    private final DefaultListModel<JoinRequestItem> joinRequestModel = new DefaultListModel<>();
    private final JList<JoinRequestItem> joinRequestList = new JList<>(joinRequestModel);
    private final JTabbedPane groupSideTabs = new JTabbedPane();
    private final JLabel groupHeader = new JLabel("Chưa có nhóm nào");
    private final JTextPane groupArea = createChatPane();
    private final JTextField groupInput = new JTextField();
    private final JButton groupImageButton = new JButton("Gửi ảnh");
    private final JButton groupSendButton = new JButton("Gửi nhóm");
    private final JButton createGroupButton = new JButton("Tạo nhóm");
    private final JButton leaveGroupButton = new JButton("Rời nhóm");
    private final JButton joinGroupButton = new JButton("Xin vào nhóm");
    private final JButton approveJoinButton = new JButton("Duyệt");
    private final JButton refuseJoinButton = new JButton("Từ chối");
    private final JButton addMemberButton = new JButton("Thêm TV");
    private final JButton kickMemberButton = new JButton("Xóa TV");
    private final JButton renameGroupButton = new JButton("Đổi tên");
    private final JButton deleteGroupButton = new JButton("Xóa nhóm");
    private final transient Map<String, Set<String>> groupMembers = new LinkedHashMap<>();
    private final transient Set<String> announcedGroups = new LinkedHashSet<>();
    private final transient Map<String, List<ChatEntry>> groupHistory = new LinkedHashMap<>();
    private final transient Map<String, Integer> groupUnread = new LinkedHashMap<>();
    /** Ảnh chụp mới nhất của toàn bộ nhóm (server gửi qua {@code GALL}/{@code GALL_END}). */
    private final transient Map<String, GroupSummary> allGroups = new LinkedHashMap<>();
    /** Yêu cầu chờ duyệt mà client này là trưởng nhóm (server gửi qua {@code GJREQ}). */
    private final transient Map<String, List<String>> pendingJoinRequests = new LinkedHashMap<>();
    private String currentGroupId;
    private int allGroupsTabIndex;
    private int joinRequestsTabIndex;

    // --- Trạng thái phiên ---
    private transient ChatClient client;
    private boolean connecting;
    private String clientName;
    private volatile boolean serverStopping;
    private int privateTabIndex;
    private int groupTabIndex;
    private File lastImageDirectory;

    public ClientFrame() {
        super("MiniChat - Client");
        initComponents();
    }

    /**
     * Một mục trong lịch sử hội thoại (có thể là dòng chữ hoặc hình ảnh kèm chú thích).
     */
    private static final class ChatEntry {

        private final String text;
        private final String fileName;
        private final byte[] imageData;
        private final ImageIcon thumbnail;

        private ChatEntry(String text, String fileName, byte[] imageData, ImageIcon thumbnail) {
            this.text = text;
            this.fileName = fileName;
            this.imageData = imageData;
            this.thumbnail = thumbnail;
        }

        static ChatEntry text(String text) {
            return new ChatEntry(text, null, null, null);
        }

        static ChatEntry image(String caption, String fileName, byte[] imageData) {
            ImageIcon thumb = buildThumbnail(imageData);
            if (thumb == null) {
                return text(caption + " [Không đọc được định dạng ảnh]");
            }
            return new ChatEntry(caption, fileName, imageData, thumb);
        }
    }

    /**
     * Một dòng trong danh sách nhóm: nhãn hiển thị + mã nhóm + số thành viên.
     */
    private static final class GroupItem {

        private final String id;
        private final int memberCount;
        private final String text;

        GroupItem(String id, String label, int memberCount) {
            this(id, label, null, memberCount);
        }

        GroupItem(String id, String label, String owner, int memberCount) {
            this.id = id;
            this.memberCount = memberCount;
            String base = (label == null || label.isBlank()) ? id : label;
            boolean hasOwner = owner != null && !owner.isBlank();
            this.text = hasOwner
                    ? base + " - " + memberCount + " TV - trưởng nhóm: " + owner
                    : base + " (" + memberCount + " thành viên)";
        }

        @Override
        public String toString() {
            return text;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof GroupItem item)) {
                return false;
            }
            return id.equals(item.id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }
    }

    /**
     * Một dòng trong danh sách "Yêu cầu chờ duyệt": client đang xin vào một nhóm
     * do chính client này làm trưởng nhóm.
     */
    private static final class JoinRequestItem {

        private final String groupId;
        private final String groupLabel;
        private final String clientName;

        JoinRequestItem(String groupId, String groupLabel, String clientName) {
            this.groupId = groupId;
            this.groupLabel = groupLabel;
            this.clientName = clientName;
        }

        @Override
        public String toString() {
            return clientName + " xin vào " + groupLabel;
        }
    }

    private void initComponents() {
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);

        // Khung gốc của cửa sổ Client gồm: thanh Kết nối/Tài khoản (NORTH) và 3 tab Chat (CENTER).
        JPanel root = new JPanel(new BorderLayout(8, 8));
        UiTheme.stylePanel(root);
        root.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        setContentPane(root);

        // Áp dụng bảng màu cam #F97316 cho toàn bộ ô nhập và nút bấm Client.
        UiTheme.styleTextField(hostField);
        UiTheme.styleTextField(portField);
        UiTheme.styleTextField(usernameField);
        UiTheme.styleTextField(passwordField);
        UiTheme.stylePrimaryButton(loginButton);
        UiTheme.styleSecondaryButton(registerButton);
        UiTheme.styleDangerButton(logoutButton);
        UiTheme.styleTextField(inputField);
        UiTheme.styleSecondaryButton(imageButton);
        UiTheme.stylePrimaryButton(sendButton);
        UiTheme.styleTextField(privateInput);
        UiTheme.styleSecondaryButton(privateImageButton);
        UiTheme.stylePrimaryButton(privateSendButton);
        UiTheme.styleTextField(groupInput);
        UiTheme.styleSecondaryButton(groupImageButton);
        UiTheme.stylePrimaryButton(groupSendButton);
        UiTheme.stylePrimaryButton(createGroupButton);
        UiTheme.styleDangerButton(leaveGroupButton);
        UiTheme.stylePrimaryButton(joinGroupButton);
        UiTheme.styleSuccessButton(approveJoinButton);
        UiTheme.styleDangerButton(refuseJoinButton);
        UiTheme.styleSecondaryButton(addMemberButton);
        UiTheme.styleDangerButton(kickMemberButton);
        UiTheme.styleSecondaryButton(renameGroupButton);
        UiTheme.styleDangerButton(deleteGroupButton);

        // Hàng 1 phía trên: IP, Cổng và nhãn Trạng thái (dùng BorderLayout để chữ trạng thái không bị cắt).
        JPanel addrPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        UiTheme.stylePanel(addrPanel);
        addrPanel.add(new JLabel("IP:"));
        addrPanel.add(hostField);
        addrPanel.add(new JLabel("Cổng:"));
        addrPanel.add(portField);
        addrPanel.add(new JLabel("   Trạng thái:"));

        statusLabel.setFont(UiTheme.UI_BOLD_FONT);
        statusLabel.setForeground(COLOR_IDLE);

        JPanel serverPanel = new JPanel(new BorderLayout(6, 0));
        UiTheme.stylePanel(serverPanel);
        serverPanel.add(addrPanel, BorderLayout.WEST);
        serverPanel.add(statusLabel, BorderLayout.CENTER);

        JPanel accountPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        UiTheme.stylePanel(accountPanel);
        accountPanel.add(new JLabel("Tài khoản:"));
        accountPanel.add(usernameField);
        accountPanel.add(new JLabel("Mật khẩu:"));
        accountPanel.add(passwordField);
        accountPanel.add(loginButton);
        accountPanel.add(registerButton);
        accountPanel.add(logoutButton);

        JPanel topPanel = new JPanel(new GridLayout(2, 1, 0, 2));
        UiTheme.styleCardPanel(topPanel, "Kết nối & Tài khoản");
        topPanel.add(serverPanel);
        topPanel.add(accountPanel);
        root.add(topPanel, BorderLayout.NORTH);

        // Khu vực tab trung tâm: Phòng chung, Chat riêng 1-1 và Chat nhóm.
        UiTheme.styleTabs(tabs);
        tabs.addTab("Phòng chung", buildLobbyPanel());
        privateTabIndex = tabs.getTabCount();
        tabs.addTab("Chat riêng", buildPrivatePanel());
        groupTabIndex = tabs.getTabCount();
        tabs.addTab("Nhóm", buildGroupPanel());
        root.add(tabs, BorderLayout.CENTER);

        // Nhấn Enter trong ô chat phòng chung mặc định kích hoạt nút Gửi.
        getRootPane().setDefaultButton(sendButton);

        // Gắn sự kiện cho các nút đăng nhập/đăng ký/đăng xuất và khu vực phòng chung.
        loginButton.addActionListener(e -> loginToServer());
        registerButton.addActionListener(e -> openRegisterDialog());
        logoutButton.addActionListener(e -> disconnectFromServer());
        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(e -> loginToServer());
        imageButton.addActionListener(e -> sendLobbyImage());
        sendButton.addActionListener(e -> sendMessage());
        inputField.addActionListener(e -> sendMessage());

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdown();
            }
        });

        appendLog("Nhập IP, cổng, tài khoản và mật khẩu rồi bấm Đăng nhập (hoặc bấm Đăng ký).");
        updateControls();

        setPreferredSize(new Dimension(1040, 640));
        setMinimumSize(new Dimension(880, 540));
        pack();
        setLocationRelativeTo(null);
    }

    private JPanel buildLobbyPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        UiTheme.stylePanel(panel);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JScrollPane scrollPane = new JScrollPane(chatArea);
        UiTheme.styleScrollPane(scrollPane, "Tin nhắn phòng chung");
        panel.add(scrollPane, BorderLayout.CENTER);

        JPanel actionButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        UiTheme.stylePanel(actionButtons);
        actionButtons.add(imageButton);
        actionButtons.add(sendButton);

        JPanel inputPanel = new JPanel(new BorderLayout(8, 0));
        UiTheme.stylePanel(inputPanel);
        inputPanel.add(new JLabel("Nội dung:"), BorderLayout.WEST);
        inputPanel.add(inputField, BorderLayout.CENTER);
        inputPanel.add(actionButtons, BorderLayout.EAST);
        panel.add(inputPanel, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildPrivatePanel() {
        JPanel panel = new JPanel(new BorderLayout());
        UiTheme.stylePanel(panel);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        onlineList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        onlineList.setVisibleRowCount(18);
        UiTheme.styleList(onlineList);
        onlineList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onPrivateTargetSelected();
            }
        });
        JScrollPane usersScroll = new JScrollPane(onlineList);
        UiTheme.styleScrollPane(usersScroll, "Client đang online");
        JPanel usersPanel = new JPanel(new BorderLayout());
        UiTheme.stylePanel(usersPanel);
        usersPanel.add(usersScroll, BorderLayout.CENTER);
        usersPanel.setPreferredSize(new Dimension(210, 0));

        UiTheme.styleHeaderBanner(privateHeader);
        JScrollPane privateScroll = new JScrollPane(privateArea);
        UiTheme.styleScrollPane(privateScroll, "Tin nhắn riêng");

        JPanel privateButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        UiTheme.stylePanel(privateButtons);
        privateButtons.add(privateImageButton);
        privateButtons.add(privateSendButton);

        JPanel privateInputPanel = new JPanel(new BorderLayout(8, 0));
        UiTheme.stylePanel(privateInputPanel);
        privateInputPanel.add(new JLabel("Nhắn riêng:"), BorderLayout.WEST);
        privateInputPanel.add(privateInput, BorderLayout.CENTER);
        privateInputPanel.add(privateButtons, BorderLayout.EAST);

        JPanel right = new JPanel(new BorderLayout(0, 8));
        UiTheme.stylePanel(right);
        right.add(privateHeader, BorderLayout.NORTH);
        right.add(privateScroll, BorderLayout.CENTER);
        right.add(privateInputPanel, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, usersPanel, right);
        UiTheme.styleSplitPane(split);
        split.setResizeWeight(0.0);
        split.setDividerLocation(210);
        panel.add(split, BorderLayout.CENTER);

        privateImageButton.addActionListener(e -> sendPrivateImageAction());
        privateSendButton.addActionListener(e -> sendPrivateMessage());
        privateInput.addActionListener(e -> sendPrivateMessage());
        return panel;
    }

    private JPanel buildGroupPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        UiTheme.stylePanel(panel);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        UiTheme.styleTabs(groupSideTabs);
        groupSideTabs.addTab("Nhóm của bạn", buildMyGroupsSection());
        allGroupsTabIndex = groupSideTabs.getTabCount();
        groupSideTabs.addTab("Tất cả nhóm", buildAllGroupsSection());
        joinRequestsTabIndex = groupSideTabs.getTabCount();
        groupSideTabs.addTab("Yêu cầu duyệt", buildJoinRequestsSection());
        groupSideTabs.setPreferredSize(new Dimension(330, 0));
        groupSideTabs.addChangeListener(e -> {
            if (groupSideTabs.getSelectedIndex() == allGroupsTabIndex) {
                // Mở tab "Tất cả nhóm" thì xin ảnh chụp mới nhất để danh sách không cũ.
                requestGroupListQuietly();
            }
        });

        UiTheme.styleHeaderBanner(groupHeader);
        JScrollPane groupChatScroll = new JScrollPane(groupArea);
        UiTheme.styleScrollPane(groupChatScroll, "Tin nhắn nhóm");

        JPanel groupActionButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        UiTheme.stylePanel(groupActionButtons);
        groupActionButtons.add(groupImageButton);
        groupActionButtons.add(groupSendButton);

        JPanel groupInputPanel = new JPanel(new BorderLayout(8, 0));
        UiTheme.stylePanel(groupInputPanel);
        groupInputPanel.add(new JLabel("Nhắn nhóm:"), BorderLayout.WEST);
        groupInputPanel.add(groupInput, BorderLayout.CENTER);
        groupInputPanel.add(groupActionButtons, BorderLayout.EAST);

        JPanel right = new JPanel(new BorderLayout(0, 8));
        UiTheme.stylePanel(right);
        right.add(buildGroupHeaderSection(), BorderLayout.NORTH);
        right.add(groupChatScroll, BorderLayout.CENTER);
        right.add(groupInputPanel, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, groupSideTabs, right);
        UiTheme.styleSplitPane(split);
        split.setResizeWeight(0.0);
        split.setDividerLocation(330);
        panel.add(split, BorderLayout.CENTER);

        createGroupButton.addActionListener(e -> createGroup());
        leaveGroupButton.addActionListener(e -> leaveGroup());
        joinGroupButton.addActionListener(e -> requestJoinSelectedGroup());
        approveJoinButton.addActionListener(e -> resolveSelectedJoinRequest(true));
        refuseJoinButton.addActionListener(e -> resolveSelectedJoinRequest(false));
        addMemberButton.addActionListener(e -> addMemberToCurrentGroup());
        kickMemberButton.addActionListener(e -> removeMemberFromCurrentGroup());
        renameGroupButton.addActionListener(e -> renameCurrentGroup());
        deleteGroupButton.addActionListener(e -> deleteCurrentGroup());
        groupImageButton.addActionListener(e -> sendGroupImageAction());
        groupSendButton.addActionListener(e -> sendGroupMessage());
        groupInput.addActionListener(e -> sendGroupMessage());
        return panel;
    }

    /**
     * Cột trái, tab 1: các nhóm mà client này đang là thành viên.
     */
    private JPanel buildMyGroupsSection() {
        groupList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        groupList.setVisibleRowCount(14);
        UiTheme.styleList(groupList);
        groupList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                onGroupSelected();
            }
        });
        JScrollPane groupScroll = new JScrollPane(groupList);
        UiTheme.styleFlatScrollPane(groupScroll);

        JPanel groupButtons = new JPanel(new GridLayout(1, 2, 6, 4));
        UiTheme.stylePanel(groupButtons);
        groupButtons.add(createGroupButton);
        groupButtons.add(leaveGroupButton);

        JPanel section = new JPanel(new BorderLayout(0, 6));
        UiTheme.stylePanel(section);
        section.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        section.add(groupScroll, BorderLayout.CENTER);
        section.add(groupButtons, BorderLayout.SOUTH);
        return section;
    }

    /**
     * Cột trái, tab 2: toàn bộ nhóm trong hệ thống để gửi yêu cầu tham gia.
     */
    private JPanel buildAllGroupsSection() {
        allGroupList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        allGroupList.setVisibleRowCount(14);
        UiTheme.styleList(allGroupList);
        allGroupList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateGroupControls();
            }
        });
        JScrollPane allScroll = new JScrollPane(allGroupList);
        UiTheme.styleFlatScrollPane(allScroll);

        JPanel buttons = new JPanel(new GridLayout(1, 1, 6, 4));
        UiTheme.stylePanel(buttons);
        buttons.add(joinGroupButton);

        JPanel section = new JPanel(new BorderLayout(0, 6));
        UiTheme.stylePanel(section);
        section.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JLabel hintLabel = new JLabel("Chọn nhóm rồi bấm \"Xin vào nhóm\" để chờ duyệt.");
        hintLabel.setForeground(UiTheme.TEXT_MUTED);
        section.add(hintLabel, BorderLayout.NORTH);
        section.add(allScroll, BorderLayout.CENTER);
        section.add(buttons, BorderLayout.SOUTH);
        return section;
    }

    /**
     * Cột trái, tab 3: yêu cầu tham gia nhóm đang chờ client này (trưởng nhóm) duyệt.
     */
    private JPanel buildJoinRequestsSection() {
        joinRequestList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        joinRequestList.setVisibleRowCount(14);
        UiTheme.styleList(joinRequestList);
        joinRequestList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                updateGroupControls();
            }
        });
        JScrollPane requestScroll = new JScrollPane(joinRequestList);
        UiTheme.styleFlatScrollPane(requestScroll);

        JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 4));
        UiTheme.stylePanel(buttons);
        buttons.add(approveJoinButton);
        buttons.add(refuseJoinButton);

        JPanel section = new JPanel(new BorderLayout(0, 6));
        UiTheme.stylePanel(section);
        section.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        section.add(requestScroll, BorderLayout.CENTER);
        section.add(buttons, BorderLayout.SOUTH);
        return section;
    }

    /**
     * Phần đầu khung chat nhóm: hàng nút dành cho trưởng nhóm + tiêu đề nhóm.
     */
    private JPanel buildGroupHeaderSection() {
        addMemberButton.setToolTipText("Thêm một client đang online vào nhóm (chỉ trưởng nhóm)");
        kickMemberButton.setToolTipText("Xóa một thành viên khỏi nhóm (chỉ trưởng nhóm)");
        renameGroupButton.setToolTipText("Đổi tên nhóm (chỉ trưởng nhóm)");
        deleteGroupButton.setToolTipText("Xóa hẳn nhóm (chỉ trưởng nhóm)");

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        UiTheme.stylePanel(toolbar);
        toolbar.add(addMemberButton);
        toolbar.add(kickMemberButton);
        toolbar.add(renameGroupButton);
        toolbar.add(deleteGroupButton);

        JPanel header = new JPanel(new BorderLayout(0, 4));
        UiTheme.stylePanel(header);
        header.add(toolbar, BorderLayout.NORTH);
        header.add(groupHeader, BorderLayout.CENTER);
        return header;
    }

    /**
     * Kiểm tra thông tin kết nối/tài khoản và mở luồng nền đăng nhập tới Server
     * (không chạy trên EDT để tránh treo giao diện khi chờ Socket).
     */
    private void loginToServer() {
        if (connecting || (client != null && client.isConnected())) {
            return;
        }

        String host = hostField.getText().trim();
        String portText = portField.getText().trim();
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (host.isEmpty()) {
            showError("Địa chỉ IP không được để trống.");
            return;
        }

        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            showError("Cổng phải là số nguyên trong khoảng 1..65535.");
            return;
        }
        if (port < 1 || port > 65535) {
            showError("Cổng phải nằm trong khoảng 1..65535.");
            return;
        }
        if (username.isEmpty()) {
            showError("Tên đăng nhập không được để trống.");
            usernameField.requestFocusInWindow();
            return;
        }
        if (password.isEmpty()) {
            showError("Mật khẩu không được để trống.");
            passwordField.requestFocusInWindow();
            return;
        }

        // Khóa nút nhập liệu trong lúc đang chờ kết nối để tránh người dùng bấm nhiều lần.
        connecting = true;
        clientName = null;
        serverStopping = false;
        updateControls();
        setStatus("Đang đăng nhập...", COLOR_WAIT);
        appendLog("--- Đang đăng nhập tài khoản \"" + username + "\" tới " + host + ":" + port + " ---");

        // Chạy tác vụ mở Socket và chờ phản hồi đăng nhập trên luồng nền (không làm đơ Swing).
        Thread worker = new Thread(() -> {
            ChatClient newClient = new ChatClient(this);
            try {
                newClient.login(host, port, username, password);
            } catch (IOException | RuntimeException e) {
                String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
                // Quay về EDT để cập nhật nhãn trạng thái và hiện thông báo lỗi.
                SwingUtilities.invokeLater(() -> {
                    connecting = false;
                    updateControls();
                    setStatus("Đăng nhập thất bại", COLOR_ERROR);
                    appendLog("--- Đăng nhập thất bại: " + reason + " ---");
                    showError("Không thể đăng nhập tới " + host + ":" + port + ".\nChi tiết: " + reason);
                });
                return;
            }

            // Đăng nhập thành công: lưu đối tượng ChatClient và mở khóa các khung chat trên EDT.
            SwingUtilities.invokeLater(() -> {
                client = newClient;
                connecting = false;
                updateControls();
                applyConnectedStatus();
                appendLog("--- Đã đăng nhập thành công tại " + host + ":" + port + " ---");
                inputField.requestFocusInWindow();
            });
        }, "client-login");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Mở hộp thoại đăng ký tài khoản mới và gửi lệnh {@code REGISTER} lên Server
     * qua kết nối Socket tạm trên luồng nền.
     */
    private void openRegisterDialog() {
        if (connecting || (client != null && client.isConnected())) {
            return;
        }

        String host = hostField.getText().trim();
        String portText = portField.getText().trim();
        if (host.isEmpty()) {
            showError("Địa chỉ IP không được để trống.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            showError("Cổng phải là số nguyên trong khoảng 1..65535.");
            return;
        }
        if (port < 1 || port > 65535) {
            showError("Cổng phải nằm trong khoảng 1..65535.");
            return;
        }

        JTextField regUserField = new JTextField(usernameField.getText().trim(), 18);
        JPasswordField regPassField = new JPasswordField(18);
        JPasswordField regConfirmField = new JPasswordField(18);

        JPanel form = new JPanel(new GridLayout(3, 2, 8, 6));
        form.add(new JLabel("Tên đăng nhập (" + Protocol.MIN_USERNAME_LENGTH + "-"
                + Protocol.MAX_USERNAME_LENGTH + " ký tự):"));
        form.add(regUserField);
        form.add(new JLabel("Mật khẩu (" + Protocol.MIN_PASSWORD_LENGTH + "-"
                + Protocol.MAX_PASSWORD_LENGTH + " ký tự):"));
        form.add(regPassField);
        form.add(new JLabel("Nhập lại mật khẩu:"));
        form.add(regConfirmField);

        int choice = JOptionPane.showConfirmDialog(this, form, "Đăng ký tài khoản mới",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }

        String regUser = regUserField.getText().trim();
        String regPass = new String(regPassField.getPassword());
        String regConfirm = new String(regConfirmField.getPassword());

        if (regUser.isEmpty()) {
            showError("Tên đăng nhập không được để trống.");
            return;
        }
        if (regPass.isEmpty()) {
            showError("Mật khẩu không được để trống.");
            return;
        }
        if (!regPass.equals(regConfirm)) {
            showError("Mật khẩu nhập lại không khớp.");
            return;
        }

        connecting = true;
        updateControls();
        setStatus("Đang đăng ký...", COLOR_WAIT);

        Thread worker = new Thread(() -> {
            String message;
            try {
                message = ChatClient.register(host, port, regUser, regPass);
            } catch (IOException | RuntimeException e) {
                String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
                SwingUtilities.invokeLater(() -> {
                    connecting = false;
                    updateControls();
                    setStatus("Đăng ký thất bại", COLOR_ERROR);
                    appendLog("--- Đăng ký thất bại: " + reason + " ---");
                    showError("Đăng ký thất bại.\nChi tiết: " + reason);
                });
                return;
            }

            SwingUtilities.invokeLater(() -> {
                connecting = false;
                usernameField.setText(regUser);
                passwordField.setText("");
                updateControls();
                setStatus("Đăng ký thành công, hãy đăng nhập", COLOR_OK);
                appendLog("--- " + message + " ---");
                JOptionPane.showMessageDialog(this,
                        message + "\nBạn có thể nhập mật khẩu và bấm Đăng nhập.",
                        "Đăng ký thành công", JOptionPane.INFORMATION_MESSAGE);
                passwordField.requestFocusInWindow();
            });
        }, "client-register");
        worker.setDaemon(true);
        worker.start();
    }

    private void disconnectFromServer() {
        ChatClient current = client;
        client = null;
        if (current != null) {
            current.disconnect();
        }
        connecting = false;
        serverStopping = false;
        resetClientIdentity();
        clearSessionState();
        updateControls();
        setStatus("Đã đăng xuất", COLOR_IDLE);
        appendLog("--- Đã đăng xuất ---");
    }

    @Override
    public void onChatMessage(String sender, String text) {
        SwingUtilities.invokeLater(() -> {
            boolean mine = clientName != null && sender.equals(clientName);
            appendLog((mine ? "Tôi: " : sender + ": ") + text);
        });
    }

    @Override
    public void onChatImage(String sender, String fileName, byte[] imageData) {
        SwingUtilities.invokeLater(() -> {
            boolean mine = sender.equals(clientName);
            String caption = formatLine((mine ? "Tôi đã gửi ảnh: " : sender + " đã gửi ảnh: ") + fileName);
            appendEntryToPane(chatArea, ChatEntry.image(caption, fileName, imageData));
        });
    }

    @Override
    public void onSystemMessage(String message) {
        if (message != null && message.contains("Server đang dừng")) {
            serverStopping = true;
        }
        SwingUtilities.invokeLater(() -> appendLog("[Hệ thống] " + message));
    }

    @Override
    public void onNameAssigned(String name) {
        SwingUtilities.invokeLater(() -> {
            clientName = name;
            setTitle("MiniChat - Client [" + name + "]");
            applyConnectedStatus();
            requestGroupListQuietly();
        });
    }

    @Override
    public void onConnectionLost(String reason) {
        SwingUtilities.invokeLater(() -> {
            if (client == null) {
                // Người dùng đã chủ động ngắt kết nối.
                return;
            }
            ChatClient lostClient = client;
            client = null;
            lostClient.disconnect();
            connecting = false;
            boolean expectedStop = serverStopping;
            serverStopping = false;
            resetClientIdentity();
            clearSessionState();
            updateControls();
            if (expectedStop) {
                setStatus("Server đã dừng", COLOR_ERROR);
                appendLog("--- Server đã dừng, kết nối đã đóng ---");
            } else {
                setStatus("Mất kết nối tới server", COLOR_ERROR);
                appendLog("--- Mất kết nối tới server: " + reason + " ---");
                showError("Mất kết nối tới server.\nChi tiết: " + reason);
            }
        });
    }

    @Override
    public void onUserList(List<String> users) {
        SwingUtilities.invokeLater(() -> {
            onlineUsers.clear();
            onlineUsers.addAll(users);
            String selected = onlineList.getSelectedValue();
            onlineModel.clear();
            for (String user : users) {
                if (!user.equals(clientName)) {
                    onlineModel.addElement(user);
                }
            }
            if (selected != null && onlineModel.contains(selected)) {
                onlineList.setSelectedValue(selected, true);
            }
            updatePrivateHeader();
            updatePrivateInputState();
        });
    }

    @Override
    public void onPrivateMessage(String sender, String target, String text) {
        SwingUtilities.invokeLater(() -> {
            String other = resolveOtherParty(sender, target);
            if (other == null) {
                return;
            }
            boolean mine = sender.equals(clientName);
            ChatEntry entry = ChatEntry.text(formatLine((mine ? "Tôi: " : sender + ": ") + text));
            addHistoryEntry(privateHistory, other, entry);
            if (other.equals(currentPrivateTarget)) {
                appendEntryToPane(privateArea, entry);
            } else {
                privateUnread.merge(other, 1, Integer::sum);
                updateTabTitles();
            }
        });
    }

    @Override
    public void onPrivateImage(String sender, String target, String fileName, byte[] imageData) {
        SwingUtilities.invokeLater(() -> {
            String other = resolveOtherParty(sender, target);
            if (other == null) {
                return;
            }
            boolean mine = sender.equals(clientName);
            String caption = formatLine((mine ? "Tôi đã gửi ảnh: " : sender + " đã gửi ảnh: ") + fileName);
            ChatEntry entry = ChatEntry.image(caption, fileName, imageData);
            addHistoryEntry(privateHistory, other, entry);
            if (other.equals(currentPrivateTarget)) {
                appendEntryToPane(privateArea, entry);
            } else {
                privateUnread.merge(other, 1, Integer::sum);
                updateTabTitles();
            }
        });
    }

    @Override
    public void onGroupCreated(String groupId, List<String> members) {
        SwingUtilities.invokeLater(() -> {
            boolean isNew = announcedGroups.add(groupId);
            groupMembers.put(groupId, new LinkedHashSet<>(members));
            updateGroupItem(groupId, members.size());
            if (isNew) {
                String notice = formatLine("[Hệ thống] Bạn đã được thêm vào nhóm "
                        + groupLabel(groupId) + " (" + members.size() + " thành viên): "
                        + String.join(", ", members));
                addHistoryEntry(groupHistory, groupId, ChatEntry.text(notice));
            }
            if (currentGroupId == null) {
                selectGroup(groupId);
            }
            if (groupId.equals(currentGroupId)) {
                updateGroupHeader();
            }
            updateTabTitles();
            updateControls();
        });
    }

    @Override
    public void onGroupMessage(String groupId, String sender, String text) {
        SwingUtilities.invokeLater(() -> {
            boolean mine = sender.equals(clientName);
            ChatEntry entry = ChatEntry.text(formatLine((mine ? "Tôi: " : sender + ": ") + text));
            addHistoryEntry(groupHistory, groupId, entry);
            if (groupId.equals(currentGroupId)) {
                appendEntryToPane(groupArea, entry);
            } else {
                groupUnread.merge(groupId, 1, Integer::sum);
                updateTabTitles();
            }
        });
    }

    @Override
    public void onGroupImage(String groupId, String sender, String fileName, byte[] imageData) {
        SwingUtilities.invokeLater(() -> {
            boolean mine = sender.equals(clientName);
            String caption = formatLine((mine ? "Tôi đã gửi ảnh: " : sender + " đã gửi ảnh: ") + fileName);
            ChatEntry entry = ChatEntry.image(caption, fileName, imageData);
            addHistoryEntry(groupHistory, groupId, entry);
            if (groupId.equals(currentGroupId)) {
                appendEntryToPane(groupArea, entry);
            } else {
                groupUnread.merge(groupId, 1, Integer::sum);
                updateTabTitles();
            }
        });
    }

    @Override
    public void onGroupMemberLeft(String groupId, String name, String reason) {
        SwingUtilities.invokeLater(() -> {
            Set<String> members = groupMembers.get(groupId);
            if (members != null) {
                members.remove(name);
                updateGroupItem(groupId, members.size());
            }
            ChatEntry entry = ChatEntry.text(formatLine("[Hệ thống] " + name + " " + reason
                    + " khỏi nhóm " + groupLabel(groupId) + "."));
            addHistoryEntry(groupHistory, groupId, entry);
            if (groupId.equals(currentGroupId)) {
                appendEntryToPane(groupArea, entry);
                updateGroupHeader();
            }
        });
    }

    @Override
    public void onGroupDeleted(String groupId, String reason) {
        SwingUtilities.invokeLater(() -> {
            String displayName = groupLabel(groupId);
            boolean wasMember = groupMembers.containsKey(groupId);
            if (wasMember) {
                removeGroupLocally(groupId);
            }
            String text = (reason == null || reason.isBlank())
                    ? "Nhóm " + displayName + " đã bị xóa."
                    : reason;
            appendLog("[Hệ thống] " + text);
            updateTabTitles();
            updateControls();
        });
    }

    @Override
    public void onGroupList(List<GroupSummary> groups) {
        SwingUtilities.invokeLater(() -> {
            applyGroupSnapshot((groups != null) ? groups : List.of());
            updateGroupControls();
        });
    }

    @Override
    public void onGroupJoinRequests(Map<String, List<String>> requests) {
        SwingUtilities.invokeLater(() -> {
            pendingJoinRequests.clear();
            if (requests != null) {
                pendingJoinRequests.putAll(requests);
            }
            rebuildJoinRequestModel();
            updateJoinRequestsTab();
            updateGroupControls();
        });
    }

    @Override
    public void onGroupJoinResult(String groupId, boolean accepted, String message) {
        SwingUtilities.invokeLater(() -> {
            String displayName = (groupId != null && !groupId.isBlank()) ? groupLabel(groupId) : "";
            String text = (message != null && !message.isBlank())
                    ? message
                    : (accepted
                            ? "Yêu cầu vào nhóm " + displayName + " đã được duyệt."
                            : "Yêu cầu vào nhóm " + displayName + " đã bị từ chối.");
            String line = formatLine("[Hệ thống] " + text);
            if (groupId != null && !groupId.isBlank()) {
                ChatEntry entry = ChatEntry.text(line);
                addHistoryEntry(groupHistory, groupId, entry);
                if (groupId.equals(currentGroupId)) {
                    appendEntryToPane(groupArea, entry);
                }
            }
            appendLog("[Hệ thống] " + text);
            if (accepted) {
                requestGroupListQuietly();
            }
        });
    }

    /**
     * Áp dụng ảnh chụp danh sách nhóm do server gửi: cập nhật cả tab "Tất cả nhóm"
     * lẫn danh sách "Nhóm của bạn" (nguồn dữ liệu chuẩn là server).
     */
    private void applyGroupSnapshot(List<GroupSummary> groups) {
        GroupItem selectedAll = allGroupList.getSelectedValue();
        allGroups.clear();
        for (GroupSummary summary : groups) {
            if (summary != null && !summary.getId().isEmpty()) {
                allGroups.put(summary.getId(), summary);
            }
        }
        allGroupModel.clear();
        for (GroupSummary summary : allGroups.values()) {
            allGroupModel.addElement(new GroupItem(summary.getId(), labelOf(summary),
                    summary.getOwner(), summary.getMemberCount()));
        }
        if (selectedAll != null) {
            selectAllGroup(selectedAll.id);
        }

        if (clientName == null) {
            return;
        }
        Set<String> mine = new LinkedHashSet<>();
        for (GroupSummary summary : allGroups.values()) {
            if (!summary.contains(clientName)) {
                continue;
            }
            mine.add(summary.getId());
            Set<String> members = groupMembers.computeIfAbsent(summary.getId(),
                    k -> new LinkedHashSet<>());
            members.clear();
            members.addAll(summary.getMembers());
            updateGroupItem(summary.getId(), summary.getMemberCount());
        }
        for (String groupId : new ArrayList<>(groupMembers.keySet())) {
            if (!mine.contains(groupId)) {
                removeGroupLocally(groupId);
            }
        }
        rebuildJoinRequestModel();
        updateGroupHeader();
        updateGroupInputState();
        updateTabTitles();
    }

    private void rebuildJoinRequestModel() {
        joinRequestModel.clear();
        for (Map.Entry<String, List<String>> entry : pendingJoinRequests.entrySet()) {
            String label = groupLabel(entry.getKey());
            for (String requester : entry.getValue()) {
                joinRequestModel.addElement(new JoinRequestItem(entry.getKey(), label, requester));
            }
        }
    }

    /**
     * @return nhãn hiển thị của nhóm (tên nhóm, chỉ rơi về mã nhóm nếu chưa có tên)
     */
    private static String labelOf(GroupSummary summary) {
        String name = summary.getName();
        if (name == null || name.isBlank()) {
            return summary.getId();
        }
        return name;
    }

    /**
     * @return nhãn của nhóm đang có trong ảnh chụp (dùng cho danh sách "Nhóm của bạn")
     */
    private String groupLabel(String groupId) {
        GroupSummary summary = allGroups.get(groupId);
        return (summary != null) ? labelOf(summary) : groupId;
    }

    private void selectAllGroup(String groupId) {
        for (int i = 0; i < allGroupModel.size(); i++) {
            if (allGroupModel.get(i).id.equals(groupId)) {
                allGroupList.setSelectedIndex(i);
                return;
            }
        }
    }

    /**
     * Xin lại danh sách nhóm; lỗi gửi được bỏ qua vì đây chỉ là làm mới giao diện.
     */
    private void requestGroupListQuietly() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        try {
            current.requestGroupList();
        } catch (IOException | RuntimeException ignored) {
            // Không ảnh hưởng chức năng chính; danh sách sẽ được cập nhật ở lần sau.
        }
    }

    private void updateJoinRequestsTab() {
        int count = joinRequestModel.size();
        if (joinRequestsTabIndex >= 0 && joinRequestsTabIndex < groupSideTabs.getTabCount()) {
            groupSideTabs.setTitleAt(joinRequestsTabIndex,
                    (count > 0) ? "Yêu cầu duyệt (" + count + ")" : "Yêu cầu duyệt");
        }
    }

    @Override
    public void onError(String code, String message) {
        SwingUtilities.invokeLater(() -> {
            String text = (message == null || message.isBlank()) ? code : message;
            appendLog("[Lỗi] " + text);
            JOptionPane.showMessageDialog(this, text, "Không thực hiện được",
                    JOptionPane.WARNING_MESSAGE);
        });
    }

    private void sendMessage() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        String text = readInput(inputField);
        if (text == null) {
            return;
        }
        try {
            current.sendMessage(text);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            appendLog("--- Không gửi được tin nhắn: " + reason + " ---");
            handleSendFailure(reason);
            return;
        }
        // Không hiển thị cục bộ: server phát lại tin nhắn cho mọi client, kể cả người gửi.
        inputField.setText("");
        inputField.requestFocusInWindow();
    }

    private void sendPrivateMessage() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        String target = currentPrivateTarget;
        if (target == null || target.isBlank()) {
            showError("Hãy chọn một client trong danh sách bên trái để chat riêng.");
            return;
        }
        if (!onlineUsers.contains(target)) {
            showError("Client " + target + " không còn online. Hãy chọn người khác.");
            updatePrivateInputState();
            return;
        }
        String text = readInput(privateInput);
        if (text == null) {
            return;
        }
        try {
            current.sendPrivateMessage(target, text);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            appendLog("--- Không gửi được tin riêng: " + reason + " ---");
            handleSendFailure(reason);
            return;
        }
        privateInput.setText("");
        privateInput.requestFocusInWindow();
    }

    private void sendGroupMessage() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        if (currentGroupId == null) {
            showError("Hãy chọn hoặc tạo một nhóm trước.");
            return;
        }
        String text = readInput(groupInput);
        if (text == null) {
            return;
        }
        try {
            current.sendGroupMessage(currentGroupId, text);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            appendLog("--- Không gửi được tin nhóm: " + reason + " ---");
            handleSendFailure(reason);
            return;
        }
        groupInput.setText("");
        groupInput.requestFocusInWindow();
    }

    @FunctionalInterface
    private interface ImageSendTask {
        void send(ChatClient client, String fileName, byte[] imageData) throws IOException;
    }

    private void sendLobbyImage() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa đăng nhập tới server.");
            return;
        }
        chooseImageAndSend((c, fileName, bytes) -> c.sendPublicImage(fileName, bytes));
    }

    private void sendPrivateImageAction() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa đăng nhập tới server.");
            return;
        }
        String target = currentPrivateTarget;
        if (target == null || target.isBlank()) {
            showError("Hãy chọn một client trong danh sách bên trái để chat riêng.");
            return;
        }
        if (!onlineUsers.contains(target)) {
            showError("Client " + target + " không còn online. Hãy chọn người khác.");
            updatePrivateInputState();
            return;
        }
        chooseImageAndSend((c, fileName, bytes) -> c.sendPrivateImage(target, fileName, bytes));
    }

    private void sendGroupImageAction() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa đăng nhập tới server.");
            return;
        }
        String groupId = currentGroupId;
        if (groupId == null) {
            showError("Hãy chọn hoặc tạo một nhóm trước.");
            return;
        }
        chooseImageAndSend((c, fileName, bytes) -> c.sendGroupImage(groupId, fileName, bytes));
    }

    /**
     * Mở hộp thoại chọn tệp ảnh (PNG, JPG, GIF, BMP), kiểm tra dung lượng tối đa 2 MB
     * và định dạng ảnh hợp lệ qua {@link ImageIO}, sau đó gửi trên luồng nền.
     */
    private void chooseImageAndSend(ImageSendTask task) {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        JFileChooser chooser = new JFileChooser(lastImageDirectory);
        chooser.setDialogTitle("Chọn hình ảnh để gửi (tối đa "
                + (Protocol.MAX_IMAGE_BYTES / (1024 * 1024)) + " MB)");
        chooser.setFileFilter(new FileNameExtensionFilter(
                "Hình ảnh (PNG, JPG, GIF, BMP)", "png", "jpg", "jpeg", "gif", "bmp"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File selectedFile = chooser.getSelectedFile();
        if (selectedFile == null) {
            return;
        }
        lastImageDirectory = selectedFile.getParentFile();

        byte[] imageBytes;
        try {
            if (selectedFile.length() > Protocol.MAX_IMAGE_BYTES) {
                showError("Ảnh quá lớn (" + Math.max(1, selectedFile.length() / 1024)
                        + " KB). Dung lượng tối đa là "
                        + (Protocol.MAX_IMAGE_BYTES / (1024 * 1024)) + " MB.");
                return;
            }
            imageBytes = Files.readAllBytes(selectedFile.toPath());
            if (imageBytes.length == 0) {
                showError("Tệp hình ảnh bị rỗng.");
                return;
            }
            if (imageBytes.length > Protocol.MAX_IMAGE_BYTES) {
                showError("Dung lượng ảnh vượt quá "
                        + (Protocol.MAX_IMAGE_BYTES / (1024 * 1024)) + " MB.");
                return;
            }
            if (ImageIO.read(new ByteArrayInputStream(imageBytes)) == null) {
                showError("Tệp đã chọn không phải hình ảnh hợp lệ (hỗ trợ PNG, JPG, GIF, BMP).");
                return;
            }
        } catch (IOException e) {
            showError("Không đọc được tệp ảnh: " + e.getMessage());
            return;
        }

        // Chuyển việc mã hóa Base64 và ghi 2 MB ra Socket sang luồng nền để UI không bị khựng.
        String fileName = selectedFile.getName();
        Thread worker = new Thread(() -> {
            try {
                task.send(current, fileName, imageBytes);
            } catch (IOException | RuntimeException e) {
                String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
                SwingUtilities.invokeLater(() -> {
                    appendLog("--- Không gửi được ảnh: " + reason + " ---");
                    handleSendFailure(reason);
                });
            }
        }, "client-send-image");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Đọc và kiểm tra nội dung từ ô nhập; trả về {@code null} nếu không hợp lệ.
     */
    private String readInput(JTextField field) {
        String text = field.getText().trim();
        if (text.isEmpty()) {
            field.requestFocusInWindow();
            return null;
        }
        if (text.length() > Protocol.MAX_MESSAGE_LENGTH) {
            showError("Tin nhắn quá dài (" + text.length() + " ký tự). Tối đa "
                    + Protocol.MAX_MESSAGE_LENGTH + " ký tự.");
            return null;
        }
        return text;
    }

    private void handleSendFailure(String reason) {
        ChatClient current = client;
        client = null;
        if (current != null) {
            current.disconnect();
        }
        connecting = false;
        resetClientIdentity();
        clearSessionState();
        updateControls();
        setStatus("Mất kết nối tới server", COLOR_ERROR);
        showError("Không thể gửi tin nhắn, kết nối tới server đã bị ngắt.\nChi tiết: " + reason);
    }

    private void createGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        int needed = Protocol.MIN_GROUP_MEMBERS - 1;
        List<String> candidates = new ArrayList<>();
        for (String user : onlineUsers) {
            if (!user.equals(clientName)) {
                candidates.add(user);
            }
        }
        if (candidates.size() < needed) {
            showError("Cần ít nhất " + Protocol.MIN_GROUP_MEMBERS + " thành viên (bạn và "
                    + needed + " người khác), nhưng hiện chỉ có " + candidates.size()
                    + " client khác đang online.");
            return;
        }

        // Tạo ô nhập tên nhóm (tùy chọn) và danh sách chọn nhiều thành viên trong hộp thoại.
        JTextField groupNameField = new JTextField(22);
        groupNameField.setToolTipText("Để trống để dùng tên mặc định");

        DefaultListModel<String> model = new DefaultListModel<>();
        for (String user : candidates) {
            model.addElement(user);
        }
        JList<String> picker = new JList<>(model);
        picker.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        picker.setVisibleRowCount(8);

        JPanel namePanel = new JPanel(new BorderLayout(0, 4));
        namePanel.add(new JLabel("Tên nhóm (tối đa " + Protocol.MAX_GROUP_NAME_LENGTH
                + " ký tự, để trống dùng tên mặc định):"), BorderLayout.NORTH);
        namePanel.add(groupNameField, BorderLayout.CENTER);

        JPanel membersPanel = new JPanel(new BorderLayout(0, 4));
        membersPanel.add(new JLabel("Chọn ít nhất " + needed + " client (bạn tự động là thành viên):"),
                BorderLayout.NORTH);
        membersPanel.add(new JScrollPane(picker), BorderLayout.CENTER);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(namePanel, BorderLayout.NORTH);
        panel.add(membersPanel, BorderLayout.CENTER);

        int choice = JOptionPane.showConfirmDialog(this, panel, "Tạo nhóm",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }

        // Kiểm tra tên nhóm và số lượng thành viên tối thiểu (>= 3) trước khi gửi lên Server.
        String groupName = groupNameField.getText().trim();
        if (groupName.length() > Protocol.MAX_GROUP_NAME_LENGTH) {
            showError("Tên nhóm tối đa " + Protocol.MAX_GROUP_NAME_LENGTH + " ký tự.");
            return;
        }

        List<String> selected = picker.getSelectedValuesList();
        if (selected.size() + 1 < Protocol.MIN_GROUP_MEMBERS) {
            showError("Nhóm cần ít nhất " + Protocol.MIN_GROUP_MEMBERS + " thành viên. Bạn đã chọn "
                    + selected.size() + " client khác.");
            return;
        }
        try {
            current.createGroup(selected, groupName);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không tạo được nhóm: " + reason);
        }
    }

    private void leaveGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server.");
            return;
        }
        String groupId = currentGroupId;
        if (groupId == null) {
            showError("Hãy chọn một nhóm để rời.");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc muốn rời nhóm " + groupLabel(groupId) + "?", "Rời nhóm",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            current.leaveGroup(groupId);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không rời được nhóm: " + reason);
            return;
        }
        removeGroupLocally(groupId);
    }

    /**
     * Gửi yêu cầu tham gia nhóm đang chọn ở tab "Tất cả nhóm".
     */
    private void requestJoinSelectedGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        GroupItem item = allGroupList.getSelectedValue();
        if (item == null) {
            showError("Hãy chọn một nhóm trong danh sách \"Tất cả nhóm\".");
            return;
        }
        if (groupMembers.containsKey(item.id)) {
            showError("Bạn đã là thành viên của nhóm " + groupLabel(item.id) + ".");
            return;
        }
        try {
            current.requestJoinGroup(item.id);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không gửi được yêu cầu tham gia nhóm: " + reason);
            return;
        }
        appendLog("[Hệ thống] Đã gửi yêu cầu tham gia nhóm " + groupLabel(item.id)
                + ". Vui lòng chờ trưởng nhóm duyệt.");
        updateGroupControls();
    }

    /**
     * Duyệt hoặc từ chối yêu cầu tham gia đang chọn ở tab "Yêu cầu duyệt".
     */
    private void resolveSelectedJoinRequest(boolean accept) {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        JoinRequestItem item = joinRequestList.getSelectedValue();
        if (item == null) {
            showError("Hãy chọn một yêu cầu trong danh sách chờ duyệt.");
            return;
        }
        try {
            if (accept) {
                current.approveGroupJoin(item.groupId, item.clientName);
            } else {
                current.refuseGroupJoin(item.groupId, item.clientName);
            }
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không xử lý được yêu cầu: " + reason);
        }
    }

    /**
     * Trưởng nhóm thêm trực tiếp một client đang online vào nhóm hiện tại.
     */
    private void addMemberToCurrentGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        String groupId = currentGroupId;
        if (groupId == null) {
            showError("Hãy chọn một nhóm trước.");
            return;
        }
        if (!canManageCurrentGroup()) {
            showError("Chỉ trưởng nhóm của " + groupLabel(groupId) + " mới được thêm thành viên.");
            return;
        }
        Set<String> members = groupMembers.getOrDefault(groupId, Set.of());
        List<String> candidates = new ArrayList<>();
        for (String user : onlineUsers) {
            if (!members.contains(user)) {
                candidates.add(user);
            }
        }
        if (candidates.isEmpty()) {
            showError("Không còn client nào đang online để thêm vào nhóm.");
            return;
        }
        DefaultListModel<String> model = new DefaultListModel<>();
        for (String user : candidates) {
            model.addElement(user);
        }
        JList<String> picker = new JList<>(model);
        picker.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        picker.setVisibleRowCount(8);

        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.add(new JLabel("Chọn client cần thêm vào nhóm " + groupLabel(groupId) + ":"),
                BorderLayout.NORTH);
        panel.add(new JScrollPane(picker), BorderLayout.CENTER);

        int choice = JOptionPane.showConfirmDialog(this, panel, "Thêm thành viên",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        for (String user : picker.getSelectedValuesList()) {
            try {
                current.addGroupMember(groupId, user);
            } catch (IOException | RuntimeException e) {
                String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
                showError("Không thêm được " + user + " vào nhóm: " + reason);
                return;
            }
        }
    }

    /**
     * Trưởng nhóm xóa một thành viên khỏi nhóm hiện tại.
     */
    private void removeMemberFromCurrentGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        String groupId = currentGroupId;
        if (groupId == null) {
            showError("Hãy chọn một nhóm trước.");
            return;
        }
        String groupLabel = groupLabel(groupId);
        if (!canManageCurrentGroup()) {
            showError("Chỉ trưởng nhóm của " + groupLabel + " mới được xóa thành viên.");
            return;
        }
        // Kiểm tra điều kiện tối thiểu: nhóm từ 3 thành viên trở xuống không được phép xóa thành viên.
        Set<String> members = groupMembers.getOrDefault(groupId, Set.of());
        if (members.size() <= Protocol.MIN_GROUP_MEMBERS) {
            showError("Không thể xóa thành viên khi nhóm " + groupLabel + " chỉ còn "
                    + members.size() + " thành viên (tối thiểu "
                    + Protocol.MIN_GROUP_MEMBERS + " thành viên).");
            return;
        }
        List<String> candidates = new ArrayList<>();
        for (String member : members) {
            if (!member.equals(clientName)) {
                candidates.add(member);
            }
        }
        if (candidates.isEmpty()) {
            showError("Nhóm " + groupLabel + " không còn thành viên nào khác để xóa.");
            return;
        }
        String member = (String) JOptionPane.showInputDialog(this,
                "Chọn thành viên cần xóa khỏi nhóm " + groupLabel + ":",
                "Xóa thành viên", JOptionPane.QUESTION_MESSAGE, null,
                candidates.toArray(), candidates.get(0));
        if (member == null) {
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "Xóa " + member + " khỏi nhóm " + groupLabel + "?", "Xác nhận xóa thành viên",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            current.removeGroupMember(groupId, member);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không xóa được thành viên: " + reason);
        }
    }

    /**
     * Trưởng nhóm đổi tên nhóm hiện tại.
     */
    private void renameCurrentGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        String groupId = currentGroupId;
        if (groupId == null) {
            showError("Hãy chọn một nhóm trước.");
            return;
        }
        if (!canManageCurrentGroup()) {
            showError("Chỉ trưởng nhóm của " + groupLabel(groupId) + " mới được đổi tên nhóm.");
            return;
        }
        GroupSummary summary = allGroups.get(groupId);
        String currentName = (summary != null && summary.getName() != null
                && !summary.getName().isBlank()) ? summary.getName() : groupId;
        String input = JOptionPane.showInputDialog(this,
                "Nhập tên mới cho nhóm " + currentName + " (tối đa "
                        + Protocol.MAX_GROUP_NAME_LENGTH + " ký tự):", currentName);
        if (input == null) {
            return;
        }
        String newName = input.trim();
        if (newName.isEmpty()) {
            showError("Tên nhóm không được để trống.");
            return;
        }
        if (newName.length() > Protocol.MAX_GROUP_NAME_LENGTH) {
            showError("Tên nhóm tối đa " + Protocol.MAX_GROUP_NAME_LENGTH + " ký tự.");
            return;
        }
        try {
            current.renameGroup(groupId, newName);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không đổi tên được nhóm: " + reason);
        }
    }

    /**
     * Trưởng nhóm xóa hẳn nhóm hiện tại.
     */
    private void deleteCurrentGroup() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            showError("Chưa kết nối tới server. Hãy bấm Kết nối trước.");
            return;
        }
        String groupId = currentGroupId;
        if (groupId == null) {
            showError("Hãy chọn một nhóm trước.");
            return;
        }
        if (!canManageCurrentGroup()) {
            showError("Chỉ trưởng nhóm của " + groupLabel(groupId) + " mới được xóa nhóm.");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Xóa hẳn nhóm " + groupLabel(groupId) + "? Mọi thành viên sẽ bị mời ra khỏi nhóm.",
                "Xóa nhóm", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            current.deleteGroupAsOwner(groupId);
        } catch (IOException | RuntimeException e) {
            String reason = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            showError("Không xóa được nhóm: " + reason);
        }
    }

    /**
     * @return {@code true} nếu client này là trưởng nhóm của nhóm đang chọn
     */
    private boolean canManageCurrentGroup() {
        return currentGroupId != null && isOwnerOf(currentGroupId);
    }

    /**
     * @param groupId mã nhóm
     * @return {@code true} nếu client này là trưởng nhóm của {@code groupId}
     */
    private boolean isOwnerOf(String groupId) {
        GroupSummary summary = allGroups.get(groupId);
        return summary != null && summary.isOwnedBy(clientName);
    }

    private void onPrivateTargetSelected() {
        String target = onlineList.getSelectedValue();
        if (target == null) {
            return;
        }
        currentPrivateTarget = target;
        privateUnread.remove(target);
        privateInput.setText("");
        renderHistory(privateArea, privateHistory.get(target));
        updatePrivateHeader();
        updatePrivateInputState();
        updateTabTitles();
        privateInput.requestFocusInWindow();
    }

    private void onGroupSelected() {
        GroupItem item = groupList.getSelectedValue();
        if (item == null) {
            currentGroupId = null;
            groupArea.setText("");
            updateGroupHeader();
            updateGroupInputState();
            return;
        }
        currentGroupId = item.id;
        groupUnread.remove(item.id);
        renderHistory(groupArea, groupHistory.get(item.id));
        updateGroupHeader();
        updateGroupInputState();
        updateGroupControls();
        updateTabTitles();
        groupInput.requestFocusInWindow();
    }

    private void selectGroup(String groupId) {
        for (int i = 0; i < groupModel.size(); i++) {
            if (groupModel.get(i).id.equals(groupId)) {
                groupList.setSelectedIndex(i);
                return;
            }
        }
    }

    private void removeGroupLocally(String groupId) {
        announcedGroups.remove(groupId);
        groupMembers.remove(groupId);
        groupHistory.remove(groupId);
        groupUnread.remove(groupId);
        int index = indexOfGroup(groupId);
        if (index >= 0) {
            groupModel.remove(index);
        }
        if (groupId.equals(currentGroupId)) {
            currentGroupId = null;
            groupList.clearSelection();
            groupArea.setText("");
            updateGroupHeader();
            updateGroupInputState();
        }
        updateTabTitles();
        updateControls();
    }

    private int indexOfGroup(String groupId) {
        for (int i = 0; i < groupModel.size(); i++) {
            if (groupModel.get(i).id.equals(groupId)) {
                return i;
            }
        }
        return -1;
    }

    private void updateGroupItem(String groupId, int memberCount) {
        GroupItem updated = new GroupItem(groupId, groupLabel(groupId), memberCount);
        int index = indexOfGroup(groupId);
        if (index >= 0) {
            groupModel.setElementAt(updated, index);
        } else {
            groupModel.addElement(updated);
        }
    }

    private void updatePrivateHeader() {
        if (currentPrivateTarget == null) {
            privateHeader.setText("Chọn một client ở danh sách bên trái");
            return;
        }
        boolean online = onlineUsers.contains(currentPrivateTarget);
        privateHeader.setText("Đang chat riêng với " + currentPrivateTarget
                + (online ? "" : " (offline)"));
    }

    private void updatePrivateInputState() {
        boolean connected = client != null && client.isConnected();
        boolean canSend = connected && currentPrivateTarget != null
                && onlineUsers.contains(currentPrivateTarget);
        privateInput.setEnabled(canSend);
        privateImageButton.setEnabled(canSend);
        privateSendButton.setEnabled(canSend);
    }

    private void updateGroupHeader() {
        if (currentGroupId == null) {
            groupHeader.setText(groupModel.isEmpty() ? "Chưa có nhóm nào" : "Chọn một nhóm ở danh sách bên trái");
            groupHeader.setToolTipText(null);
            return;
        }
        Set<String> members = groupMembers.get(currentGroupId);
        int count = (members != null) ? members.size() : 0;
        GroupSummary summary = allGroups.get(currentGroupId);
        String label = (summary != null) ? labelOf(summary) : currentGroupId;
        String owner = (summary != null) ? summary.getOwner() : "";
        boolean leader = isOwnerOf(currentGroupId);
        StringBuilder text = new StringBuilder("Nhóm ").append(label)
                .append(" (").append(count).append(" thành viên)");
        if (!owner.isBlank()) {
            text.append(leader ? " - bạn là trưởng nhóm" : " - trưởng nhóm: " + owner);
        }
        groupHeader.setText(text.toString());
        groupHeader.setToolTipText((members != null && !members.isEmpty())
                ? "Thành viên: " + String.join(", ", members)
                : null);
    }

    /**
     * Bật/tắt nút "Xin vào nhóm", "Duyệt"/"Từ chối" và các nút dành cho trưởng nhóm.
     */
    private void updateGroupControls() {
        boolean connected = client != null && client.isConnected();

        GroupItem selectedAll = allGroupList.getSelectedValue();
        joinGroupButton.setEnabled(connected && selectedAll != null
                && !groupMembers.containsKey(selectedAll.id));

        JoinRequestItem selectedRequest = joinRequestList.getSelectedValue();
        approveJoinButton.setEnabled(connected && selectedRequest != null);
        refuseJoinButton.setEnabled(connected && selectedRequest != null);

        boolean leader = connected && canManageCurrentGroup();
        addMemberButton.setEnabled(leader);
        kickMemberButton.setEnabled(leader);
        renameGroupButton.setEnabled(leader);
        deleteGroupButton.setEnabled(leader);
    }

    private void updateGroupInputState() {
        boolean connected = client != null && client.isConnected();
        boolean canSend = connected && currentGroupId != null;
        groupInput.setEnabled(canSend);
        groupImageButton.setEnabled(canSend);
        groupSendButton.setEnabled(canSend);
    }

    /**
     * Bật/tắt các thành phần điều khiển theo trạng thái kết nối hiện tại.
     */
    private void updateControls() {
        boolean connected = client != null && client.isConnected();
        boolean editable = !connected && !connecting;

        hostField.setEnabled(editable);
        portField.setEnabled(editable);
        usernameField.setEnabled(editable);
        passwordField.setEnabled(editable);
        loginButton.setEnabled(editable);
        registerButton.setEnabled(editable);
        logoutButton.setEnabled(connected && !connecting);
        inputField.setEnabled(connected);
        imageButton.setEnabled(connected);
        sendButton.setEnabled(connected);
        createGroupButton.setEnabled(connected);
        leaveGroupButton.setEnabled(connected && currentGroupId != null);
        updatePrivateInputState();
        updateGroupInputState();
        updateGroupControls();
    }

    private void clearSessionState() {
        onlineUsers.clear();
        onlineModel.clear();
        privateHistory.clear();
        privateUnread.clear();
        currentPrivateTarget = null;
        privateArea.setText("");
        privateInput.setText("");
        privateHeader.setText("Chọn một client ở danh sách bên trái");

        groupMembers.clear();
        announcedGroups.clear();
        groupHistory.clear();
        groupUnread.clear();
        groupModel.clear();
        allGroups.clear();
        allGroupModel.clear();
        pendingJoinRequests.clear();
        joinRequestModel.clear();
        currentGroupId = null;
        groupArea.setText("");
        groupInput.setText("");
        groupHeader.setText("Chưa có nhóm nào");
        groupHeader.setToolTipText(null);
        updateJoinRequestsTab();
        updateTabTitles();
        updatePrivateInputState();
        updateGroupInputState();
        updateGroupControls();
    }

    private void updateTabTitles() {
        int privateTotal = 0;
        for (int count : privateUnread.values()) {
            privateTotal += count;
        }
        int groupTotal = 0;
        for (int count : groupUnread.values()) {
            groupTotal += count;
        }
        tabs.setTitleAt(privateTabIndex, (privateTotal > 0)
                ? "Chat riêng (" + privateTotal + ")" : "Chat riêng");
        tabs.setTitleAt(groupTabIndex, (groupTotal > 0)
                ? "Nhóm (" + groupTotal + ")" : "Nhóm");
    }

    private String resolveOtherParty(String sender, String target) {
        if (clientName != null && sender.equals(clientName)) {
            return (target == null || target.isBlank()) ? sender : target;
        }
        if (sender == null || sender.isBlank()) {
            return (target == null || target.isBlank()) ? null : target;
        }
        return sender;
    }

    private static void addHistoryEntry(Map<String, List<ChatEntry>> histories, String key, ChatEntry entry) {
        List<ChatEntry> history = histories.computeIfAbsent(key, k -> new ArrayList<>());
        history.add(entry);
        while (history.size() > MAX_HISTORY_LINES) {
            history.remove(0);
        }
    }

    private static String formatLine(String message) {
        return "[" + LocalTime.now().format(TIME_FORMAT) + "] " + message;
    }

    /**
     * Tạo khung hiển thị nội dung chat dùng {@link JTextPane} để chèn được cả chữ
     * nhiều màu và hình ảnh thu nhỏ trực tiếp trong hội thoại.
     */
    private static JTextPane createChatPane() {
        JTextPane pane = new JTextPane();
        pane.setEditable(false);
        pane.setBackground(UiTheme.BG_CARD);
        pane.setForeground(UiTheme.TEXT_PRIMARY);
        pane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        pane.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        return pane;
    }

    /**
     * Vẽ lại toàn bộ lịch sử (chữ + ảnh) khi người dùng chuyển giữa các hội thoại
     * ở tab Chat riêng hoặc tab Nhóm.
     */
    private void renderHistory(JTextPane pane, List<ChatEntry> history) {
        pane.setText("");
        if (history == null || history.isEmpty()) {
            return;
        }
        for (ChatEntry entry : history) {
            appendEntryToPane(pane, entry);
        }
    }

    /**
     * Chèn một mục tin nhắn (dòng chữ tô màu và ảnh thu nhỏ bấm vào được nếu có) vào cuối {@code pane}.
     */
    private void appendEntryToPane(JTextPane pane, ChatEntry entry) {
        StyledDocument doc = pane.getStyledDocument();
        try {
            // Chèn dòng chú thích/tin nhắn có tô màu trước.
            insertStyledLine(doc, entry.text);
            if (entry.thumbnail != null) {
                // Đặt con trỏ ở cuối văn bản rồi nhúng JLabel chứa ảnh thu nhỏ trực tiếp vào JTextPane.
                pane.setCaretPosition(doc.getLength());
                JLabel imgLabel = new JLabel(entry.thumbnail);
                imgLabel.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UiTheme.PRIMARY_BORDER, 1),
                        BorderFactory.createEmptyBorder(3, 3, 3, 3)));
                imgLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                imgLabel.setToolTipText("Bấm để xem ảnh lớn hoặc lưu ảnh: " + entry.fileName);
                // Bấm vào ảnh thu nhỏ để mở hộp thoại xem phóng to và lưu ảnh về máy.
                imgLabel.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        showImagePreviewDialog(entry.fileName, entry.imageData);
                    }
                });
                pane.insertComponent(imgLabel);
                doc.insertString(doc.getLength(), System.lineSeparator(), makeAttrs(UiTheme.TEXT_PRIMARY, false, false));
            }
            pane.setCaretPosition(doc.getLength());
        } catch (BadLocationException ignored) {
            // Không xảy ra vì luôn chèn tại doc.getLength().
        }
    }

    /**
     * Tô màu từng phần của một dòng nhật ký/tin nhắn trong {@link StyledDocument}:
     * mốc giờ (xám), hệ thống (xanh lá), lỗi (đỏ), tên "Tôi" (cam đậm), người khác (xanh ngọc).
     */
    private static void insertStyledLine(StyledDocument doc, String fullLine) throws BadLocationException {
        String body = fullLine;
        // Tách phần mốc giờ [HH:mm:ss] ở đầu dòng (11 ký tự) để tô màu xám nhạt.
        if (fullLine.length() >= 11 && fullLine.charAt(0) == '[' && fullLine.charAt(9) == ']'
                && fullLine.charAt(10) == ' ') {
            String timestamp = fullLine.substring(0, 11);
            doc.insertString(doc.getLength(), timestamp, makeAttrs(UiTheme.TEXT_MUTED, false, false));
            body = fullLine.substring(11);
        }

        // Phân màu theo loại thông báo: hệ thống (xanh lá), lỗi (đỏ), trạng thái --- (xám nghiêng).
        if (body.startsWith("[Hệ thống]")) {
            doc.insertString(doc.getLength(), body + System.lineSeparator(),
                    makeAttrs(UiTheme.SUCCESS_HOVER, false, true));
            return;
        }
        if (body.startsWith("[Lỗi]") || body.startsWith("--- Không ")
                || body.startsWith("--- Mất kết nối") || body.startsWith("--- Server đã dừng")
                || body.startsWith("--- Đăng nhập thất bại") || body.startsWith("--- Đăng ký thất bại")) {
            doc.insertString(doc.getLength(), body + System.lineSeparator(),
                    makeAttrs(UiTheme.DANGER, false, false));
            return;
        }
        if (body.startsWith("---")) {
            doc.insertString(doc.getLength(), body + System.lineSeparator(),
                    makeAttrs(UiTheme.TEXT_MUTED, false, true));
            return;
        }

        int imageTagIdx = body.indexOf(" đã gửi ảnh: ");
        if (imageTagIdx > 0) {
            String sender = body.substring(0, imageTagIdx);
            Color senderColor = "Tôi".equals(sender) ? UiTheme.PRIMARY_HOVER : UiTheme.SENDER_OTHER;
            doc.insertString(doc.getLength(), sender, makeAttrs(senderColor, true, false));
            doc.insertString(doc.getLength(), body.substring(imageTagIdx) + System.lineSeparator(),
                    makeAttrs(UiTheme.TEXT_PRIMARY, false, false));
            return;
        }

        int colonIdx = body.indexOf(": ");
        if (colonIdx > 0) {
            String sender = body.substring(0, colonIdx + 1);
            String pureSender = body.substring(0, colonIdx);
            Color senderColor = "Tôi".equals(pureSender) ? UiTheme.PRIMARY_HOVER : UiTheme.SENDER_OTHER;
            doc.insertString(doc.getLength(), sender, makeAttrs(senderColor, true, false));
            doc.insertString(doc.getLength(), body.substring(colonIdx + 1) + System.lineSeparator(),
                    makeAttrs(UiTheme.TEXT_PRIMARY, false, false));
            return;
        }

        doc.insertString(doc.getLength(), body + System.lineSeparator(),
                makeAttrs(UiTheme.TEXT_PRIMARY, false, false));
    }

    private static SimpleAttributeSet makeAttrs(Color color, boolean bold, boolean italic) {
        SimpleAttributeSet attrs = new SimpleAttributeSet();
        StyleConstants.setFontFamily(attrs, Font.MONOSPACED);
        StyleConstants.setFontSize(attrs, 13);
        StyleConstants.setForeground(attrs, color);
        StyleConstants.setBold(attrs, bold);
        StyleConstants.setItalic(attrs, italic);
        return attrs;
    }

    /**
     * Giải mã mảng byte ảnh và thu nhỏ theo tỉ lệ để làm ảnh xem trước (tối đa 280x210 px).
     */
    private static ImageIcon buildThumbnail(byte[] imageData) {
        if (imageData == null || imageData.length == 0) {
            return null;
        }
        try {
            BufferedImage original = ImageIO.read(new ByteArrayInputStream(imageData));
            if (original == null) {
                return null;
            }
            int w = original.getWidth();
            int h = original.getHeight();
            double scale = Math.min(1.0, Math.min((double) THUMB_MAX_WIDTH / w, (double) THUMB_MAX_HEIGHT / h));
            int targetW = Math.max(1, (int) Math.round(w * scale));
            int targetH = Math.max(1, (int) Math.round(h * scale));
            if (scale >= 1.0) {
                return new ImageIcon(original);
            }
            BufferedImage scaled = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = scaled.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(original, 0, 0, targetW, targetH, null);
            g2.dispose();
            return new ImageIcon(scaled);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Mở cửa sổ xem ảnh cỡ lớn khi bấm vào ảnh thu nhỏ và cho phép lưu ảnh về máy.
     */
    private void showImagePreviewDialog(String fileName, byte[] imageData) {
        if (imageData == null || imageData.length == 0) {
            return;
        }
        BufferedImage img;
        try {
            img = ImageIO.read(new ByteArrayInputStream(imageData));
        } catch (IOException e) {
            showError("Không đọc được dữ liệu ảnh: " + e.getMessage());
            return;
        }
        if (img == null) {
            showError("Không thể hiển thị hình ảnh này.");
            return;
        }

        double scale = Math.min(1.0, Math.min(840.0 / img.getWidth(), 600.0 / img.getHeight()));
        Image displayImg = (scale < 1.0)
                ? img.getScaledInstance(Math.max(1, (int) Math.round(img.getWidth() * scale)),
                        Math.max(1, (int) Math.round(img.getHeight() * scale)), Image.SCALE_SMOOTH)
                : img;

        JDialog dialog = new JDialog(this, "Xem ảnh - " + fileName, true);
        dialog.getContentPane().setBackground(UiTheme.BG_APP);
        dialog.setLayout(new BorderLayout(8, 8));
        JLabel preview = new JLabel(new ImageIcon(displayImg));
        preview.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JScrollPane previewScroll = new JScrollPane(preview);
        UiTheme.styleFlatScrollPane(previewScroll);
        dialog.add(previewScroll, BorderLayout.CENTER);

        JButton saveBtn = new JButton("Lưu ảnh...");
        UiTheme.stylePrimaryButton(saveBtn);
        saveBtn.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(lastImageDirectory);
            chooser.setSelectedFile(new File(fileName));
            if (chooser.showSaveDialog(dialog) == JFileChooser.APPROVE_OPTION) {
                File outFile = chooser.getSelectedFile();
                if (outFile != null) {
                    lastImageDirectory = outFile.getParentFile();
                    try {
                        Files.write(outFile.toPath(), imageData);
                        JOptionPane.showMessageDialog(dialog,
                                "Đã lưu ảnh vào " + outFile.getAbsolutePath(),
                                "Lưu thành công", JOptionPane.INFORMATION_MESSAGE);
                    } catch (IOException ex) {
                        showError("Không lưu được ảnh: " + ex.getMessage());
                    }
                }
            }
        });
        JButton closeBtn = new JButton("Đóng");
        UiTheme.styleSecondaryButton(closeBtn);
        closeBtn.addActionListener(e -> dialog.dispose());

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        UiTheme.stylePanel(btnPanel);
        btnPanel.add(saveBtn);
        btnPanel.add(closeBtn);
        dialog.add(btnPanel, BorderLayout.SOUTH);

        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /**
     * Cập nhật nhãn trạng thái theo kết nối hiện tại, kèm tên định danh nếu đã có.
     */
    private void applyConnectedStatus() {
        ChatClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        String name = (clientName != null) ? clientName + " @ " : "";
        setStatus("Đã đăng nhập - " + name + current.getHost() + ":" + current.getPort(), COLOR_OK);
    }

    /**
     * Xóa tên định danh và tiêu đề khi không còn kết nối.
     */
    private void resetClientIdentity() {
        clientName = null;
        setTitle("MiniChat - Client");
    }

    private void shutdown() {
        ChatClient current = client;
        client = null;
        if (current != null) {
            current.disconnect();
        }
        dispose();
        System.exit(0);
    }

    /**
     * Ghi nhật ký vào tab phòng chung, an toàn với Swing: luôn thực hiện trên EDT.
     */
    private void appendLog(String message) {
        ChatEntry entry = ChatEntry.text(formatLine(message));
        if (SwingUtilities.isEventDispatchThread()) {
            appendEntryToPane(chatArea, entry);
        } else {
            SwingUtilities.invokeLater(() -> appendEntryToPane(chatArea, entry));
        }
    }

    private void setStatus(String text, Color color) {
        statusLabel.setText(text);
        statusLabel.setForeground(color);
        if (statusLabel.getParent() != null) {
            statusLabel.getParent().revalidate();
            statusLabel.getParent().repaint();
        }
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Lỗi", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | UnsupportedLookAndFeelException ignored) {
                // Dùng giao diện mặc định của Java nếu không đổi được Look and Feel.
            }
            UiTheme.applyGlobalDefaults();
            new ClientFrame().setVisible(true);
        });
    }
}
