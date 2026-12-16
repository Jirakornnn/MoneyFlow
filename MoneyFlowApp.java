import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.KeySpec;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** โปรแกรมจัดการรายรับรายจ่ายด้วย Java ล้วน สำหรับ MoneyFlow MVP */
public final class MoneyFlowApp {
    private static final Path DATA_FILE = Path.of("moneyflow-data.bin");
    private static final Scanner INPUT = new Scanner(System.in, StandardCharsets.UTF_8);
    private static final Database DATABASE = loadDatabase();
    private static User currentUser;

    private MoneyFlowApp() { }

    public static void run() {
        configureUtf8Output();
        System.out.println("\nเริ่มต้น MoneyFlow");

        try {
            boolean running = true;
            while (running) {
                if (currentUser == null) {
                    running = authenticationMenu();
                } else {
                    mainMenu();
                }
            }
        } catch (ExitProgram ignored) {
            // ออกจากโปรแกรมตามคำสั่งของผู้ใช้
        }

        saveDatabase();
        INPUT.close();
        System.out.println("ขอบคุณที่ใช้ MoneyFlow");
    }

    private static void configureUtf8Output() {
        System.setOut(new java.io.PrintStream(System.out, true, StandardCharsets.UTF_8));
    }

    private static boolean authenticationMenu() {
        System.out.println("\n========== MONEYFLOW ==========");
        System.out.println("1. สมัครสมาชิก");
        System.out.println("2. เข้าสู่ระบบ");
        System.out.println("0. ออกจากโปรแกรม");

        switch (readRequired("เลือกเมนู: ")) {
            case "1" -> register();
            case "2" -> login();
            case "0" -> { return false; }
            default -> message("เมนูไม่ถูกต้อง");
        }
        return true;
    }

    private static void mainMenu() {
        System.out.println("\n========== MONEYFLOW ==========");
        System.out.println("ผู้ใช้: " + currentUser.name + " (" + currentUser.email + ")");
        System.out.println("1. Dashboard / ภาพรวมการเงิน");
        System.out.println("2. เพิ่มรายรับหรือรายจ่าย");
        System.out.println("3. ประวัติธุรกรรมและ Filter");
        System.out.println("4. แก้ไขรายการ");
        System.out.println("5. ลบรายการ");
        System.out.println("6. จัดการหมวดหมู่");
        System.out.println("7. รายงานประจำเดือน / Export CSV");
        System.out.println("8. ออกจากระบบ");
        System.out.println("0. ปิดโปรแกรม");

        switch (readRequired("เลือกเมนู: ")) {
            case "1" -> dashboard();
            case "2" -> addTransaction();
            case "3" -> transactionHistory();
            case "4" -> editTransaction();
            case "5" -> deleteTransaction();
            case "6" -> categoryMenu();
            case "7" -> monthlyReport();
            case "8" -> { currentUser = null; message("ออกจากระบบแล้ว"); }
            case "0" -> { currentUser = null; throw new ExitProgram(); }
            default -> message("เมนูไม่ถูกต้อง");
        }
    }

    private static void register() {
        System.out.println("\n--- สมัครสมาชิก ---");
        String name = readRequired("ชื่อ: ");
        String email = readRequired("อีเมล: ").toLowerCase(Locale.ROOT);
        if (DATABASE.users.stream().anyMatch(user -> user.email.equals(email))) {
            message("อีเมลนี้ถูกใช้งานแล้ว");
            return;
        }

        String password = readRequired("รหัสผ่าน (อย่างน้อย 6 ตัวอักษร): ");
        if (password.length() < 6) {
            message("รหัสผ่านต้องมีอย่างน้อย 6 ตัวอักษร");
            return;
        }

        String salt = Passwords.newSalt();
        User user = new User(UUID.randomUUID().toString(), name, email,
                Passwords.hash(password, salt), salt);
        seedCategories(user);
        DATABASE.users.add(user);
        saveDatabase();
        currentUser = user;
        message("สมัครสมาชิกสำเร็จ ยินดีต้อนรับ " + name);
    }

    private static void login() {
        System.out.println("\n--- เข้าสู่ระบบ ---");
        String email = readRequired("อีเมล: ").toLowerCase(Locale.ROOT);
        String password = readRequired("รหัสผ่าน: ");
        User user = DATABASE.users.stream()
                .filter(item -> item.email.equals(email))
                .findFirst()
                .orElse(null);

        if (user == null || !Passwords.matches(password, user.passwordHash, user.passwordSalt)) {
            message("อีเมลหรือรหัสผ่านไม่ถูกต้อง");
            return;
        }
        currentUser = user;
        message("เข้าสู่ระบบสำเร็จ");
    }

    private static void dashboard() {
        List<TransactionRecord> transactions = currentUser.transactions;
        BigDecimal income = totalOf(transactions, TransactionType.INCOME);
        BigDecimal expense = totalOf(transactions, TransactionType.EXPENSE);

        System.out.println("\n--- Dashboard ---");
        System.out.println("รายรับทั้งหมด : " + money(income));
        System.out.println("รายจ่ายทั้งหมด: " + money(expense));
        System.out.println("ยอดคงเหลือ    : " + money(income.subtract(expense)));
        System.out.println("จำนวนธุรกรรม  : " + transactions.size());

        System.out.println("\nธุรกรรมล่าสุด");
        List<TransactionRecord> latest = sorted(transactions).stream().limit(5).collect(Collectors.toList());
        printTransactions(latest);
        printExpenseBreakdown(transactions);
    }

    private static void addTransaction() {
        System.out.println("\n--- เพิ่มรายการ ---");
        TransactionType type = readType();
        BigDecimal amount = readPositiveAmount("จำนวนเงิน: ");
        Category category = chooseCategory(type);
        if (category == null) return;
        LocalDate date = readDateOrToday("วันที่ (yyyy-MM-dd) [Enter = วันนี้]: ");
        String description = readOptional("รายละเอียด: ");

        currentUser.transactions.add(new TransactionRecord(
                UUID.randomUUID().toString(), type, amount, category.id, description, date));
        saveDatabase();
        message("เพิ่มรายการเรียบร้อย");
    }

    private static void transactionHistory() {
        System.out.println("\n--- ประวัติธุรกรรม ---");
        TransactionType type = readOptionalType("ประเภท [ทั้งหมด/รายรับ/รายจ่าย]: ");
        LocalDate from = readOptionalDate("ตั้งแต่วันที่ (yyyy-MM-dd) [Enter = ไม่กำหนด]: ");
        LocalDate to = readOptionalDate("ถึงวันที่ (yyyy-MM-dd) [Enter = ไม่กำหนด]: ");
        String keyword = readOptional("ค้นหาในรายละเอียดหรือหมวดหมู่: ").toLowerCase(Locale.ROOT);

        List<TransactionRecord> result = filterTransactions(type, from, to, keyword);
        printTransactions(result);
        System.out.println("รวมรายการที่แสดง: " + result.size());
        System.out.println("ยอดรายรับ: " + money(totalOf(result, TransactionType.INCOME)));
        System.out.println("ยอดรายจ่าย: " + money(totalOf(result, TransactionType.EXPENSE)));
    }

    private static void editTransaction() {
        System.out.println("\n--- แก้ไขรายการ ---");
        TransactionRecord transaction = chooseTransaction();
        if (transaction == null) return;

        System.out.println("กด Enter เพื่อใช้ค่าเดิม");
        String amountText = readOptional("จำนวนเงินเดิม " + money(transaction.amount) + ": ");
        if (!amountText.isBlank()) {
            try {
                BigDecimal amount = new BigDecimal(amountText).setScale(2, RoundingMode.HALF_UP);
                if (amount.compareTo(BigDecimal.ZERO) <= 0) throw new NumberFormatException();
                transaction.amount = amount;
            } catch (NumberFormatException exception) {
                message("จำนวนเงินไม่ถูกต้อง ยกเลิกการแก้ไข");
                return;
            }
        }

        String dateText = readOptional("วันที่เดิม " + transaction.date + ": ");
        if (!dateText.isBlank()) {
            try { transaction.date = LocalDate.parse(dateText); }
            catch (DateTimeParseException exception) { message("รูปแบบวันที่ไม่ถูกต้อง"); return; }
        }
        String description = readOptional("รายละเอียดเดิม " + transaction.description + ": ");
        if (!description.isBlank()) transaction.description = description;

        String changeCategory = readOptional("เปลี่ยนหมวดหมู่หรือไม่ (y/N): ");
        if (changeCategory.equalsIgnoreCase("y")) {
            Category category = chooseCategory(transaction.type);
            if (category != null) transaction.categoryId = category.id;
        }
        saveDatabase();
        message("แก้ไขรายการเรียบร้อย");
    }

    private static void deleteTransaction() {
        System.out.println("\n--- ลบรายการ ---");
        TransactionRecord transaction = chooseTransaction();
        if (transaction == null) return;
        String confirmation = readOptional("ยืนยันการลบรายการนี้หรือไม่ (พิมพ์ ลบ): ");
        if (!confirmation.equals("ลบ")) {
            message("ยกเลิกการลบ");
            return;
        }
        currentUser.transactions.remove(transaction);
        saveDatabase();
        message("ลบรายการเรียบร้อย");
    }

    private static void categoryMenu() {
        while (true) {
            System.out.println("\n--- จัดการหมวดหมู่ ---");
            for (Category category : currentUser.categories) {
                System.out.println(category.id.substring(0, 6) + " | " + typeLabel(category.type) + " | " + category.name);
            }
            System.out.println("1. เพิ่มหมวดหมู่");
            System.out.println("2. ลบหมวดหมู่");
            System.out.println("0. กลับเมนูหลัก");
            String choice = readRequired("เลือกเมนู: ");
            if (choice.equals("0")) return;
            if (choice.equals("1")) {
                TransactionType type = readType();
                String name = readRequired("ชื่อหมวดหมู่: ");
                if (currentUser.categories.stream().anyMatch(item -> item.type == type && item.name.equalsIgnoreCase(name))) {
                    message("มีหมวดหมู่นี้แล้ว");
                } else {
                    currentUser.categories.add(new Category(UUID.randomUUID().toString(), name, type));
                    saveDatabase();
                    message("เพิ่มหมวดหมู่แล้ว");
                }
            } else if (choice.equals("2")) {
                String idPrefix = readRequired("พิมพ์รหัสหมวดหมู่ 6 ตัวแรก: ");
                Category category = currentUser.categories.stream().filter(item -> item.id.startsWith(idPrefix)).findFirst().orElse(null);
                if (category == null) { message("ไม่พบหมวดหมู่"); continue; }
                if (currentUser.transactions.stream().anyMatch(item -> item.categoryId.equals(category.id))) { message("หมวดหมู่นี้มีรายการใช้งานอยู่ ลบไม่ได้"); continue; }
                currentUser.categories.remove(category);
                saveDatabase();
                message("ลบหมวดหมู่แล้ว");
            } else {
                message("เมนูไม่ถูกต้อง");
            }
        }
    }

    private static void monthlyReport() {
        System.out.println("\n--- รายงานประจำเดือน ---");
        YearMonth month = readMonth();
        List<TransactionRecord> transactions = currentUser.transactions.stream()
                .filter(item -> YearMonth.from(item.date).equals(month))
                .sorted(Comparator.comparing(item -> item.date))
                .collect(Collectors.toList());
        BigDecimal income = totalOf(transactions, TransactionType.INCOME);
        BigDecimal expense = totalOf(transactions, TransactionType.EXPENSE);
        System.out.println("เดือน: " + month);
        System.out.println("รายรับ : " + money(income));
        System.out.println("รายจ่าย: " + money(expense));
        System.out.println("คงเหลือ: " + money(income.subtract(expense)));
        printExpenseBreakdown(transactions);

        String export = readOptional("ส่งออก CSV หรือไม่ (y/N): ");
        if (export.equalsIgnoreCase("y")) exportCsv(transactions, "moneyflow-report-" + month + ".csv");
    }

    private static void exportCsv(List<TransactionRecord> transactions, String filename) {
        List<String> lines = new ArrayList<>();
        lines.add("วันที่,รายละเอียด,หมวดหมู่,ประเภท,จำนวนเงิน");
        for (TransactionRecord transaction : transactions) {
            lines.add(String.join(",", csv(transaction.date), csv(transaction.description),
                    csv(categoryName(transaction.categoryId)), csv(typeLabel(transaction.type)), csv(transaction.amount)));
        }
        try {
            Files.write(Path.of(filename), lines, StandardCharsets.UTF_8);
            message("ส่งออกไฟล์แล้ว: " + Path.of(filename).toAbsolutePath());
        } catch (IOException exception) {
            message("ไม่สามารถสร้างไฟล์ CSV ได้: " + exception.getMessage());
        }
    }

    private static String csv(Object value) {
        return "\"" + String.valueOf(value == null ? "" : value).replace("\"", "\"\"") + "\"";
    }

    private static List<TransactionRecord> filterTransactions(TransactionType type, LocalDate from, LocalDate to, String keyword) {
        return sorted(currentUser.transactions).stream().filter(transaction ->
                (type == null || transaction.type == type)
                && (from == null || !transaction.date.isBefore(from))
                && (to == null || !transaction.date.isAfter(to))
                && (keyword.isBlank() || transaction.description.toLowerCase(Locale.ROOT).contains(keyword)
                    || categoryName(transaction.categoryId).toLowerCase(Locale.ROOT).contains(keyword)))
                .collect(Collectors.toList());
    }

    private static List<TransactionRecord> sorted(List<TransactionRecord> transactions) {
        return transactions.stream().sorted(Comparator.comparing((TransactionRecord item) -> item.date).reversed()
                .thenComparing(item -> item.createdAt, Comparator.reverseOrder())).collect(Collectors.toList());
    }

    private static void printTransactions(List<TransactionRecord> transactions) {
        if (transactions.isEmpty()) { System.out.println("ยังไม่มีรายการ"); return; }
        System.out.printf("%-3s %-12s %-12s %-18s %-14s %s%n", "#", "วันที่", "ประเภท", "หมวดหมู่", "จำนวนเงิน", "รายละเอียด");
        System.out.println("-".repeat(82));
        for (int index = 0; index < transactions.size(); index++) {
            TransactionRecord item = transactions.get(index);
            System.out.printf("%-3d %-12s %-12s %-18s %-14s %s%n", index + 1, item.date, typeLabel(item.type),
                    categoryName(item.categoryId), money(item.amount), item.description);
        }
    }

    private static void printExpenseBreakdown(List<TransactionRecord> transactions) {
        System.out.println("\nสรุปรายจ่ายตามหมวดหมู่");
        List<CategoryTotal> totals = currentUser.categories.stream().filter(category -> category.type == TransactionType.EXPENSE)
                .map(category -> new CategoryTotal(category.name, transactions.stream().filter(item -> item.type == TransactionType.EXPENSE && item.categoryId.equals(category.id)).map(item -> item.amount).reduce(BigDecimal.ZERO, BigDecimal::add)))
                .filter(item -> item.total.compareTo(BigDecimal.ZERO) > 0).sorted(Comparator.comparing(item -> item.total, Comparator.reverseOrder())).collect(Collectors.toList());
        if (totals.isEmpty()) { System.out.println("ยังไม่มีข้อมูลรายจ่าย"); return; }
        for (CategoryTotal total : totals) System.out.println("- " + total.name + ": " + money(total.total));
    }

    private static TransactionRecord chooseTransaction() {
        List<TransactionRecord> transactions = sorted(currentUser.transactions);
        printTransactions(transactions);
        if (transactions.isEmpty()) return null;
        int number = readInt("เลือกหมายเลขรายการ: ", 1, transactions.size());
        return transactions.get(number - 1);
    }

    private static Category chooseCategory(TransactionType type) {
        List<Category> categories = currentUser.categories.stream().filter(category -> category.type == type).collect(Collectors.toList());
        if (categories.isEmpty()) { message("ยังไม่มีหมวดหมู่ประเภทนี้ กรุณาเพิ่มหมวดหมู่ก่อน"); return null; }
        System.out.println("หมวดหมู่ " + typeLabel(type));
        for (int index = 0; index < categories.size(); index++) System.out.println((index + 1) + ". " + categories.get(index).name);
        return categories.get(readInt("เลือกหมวดหมู่: ", 1, categories.size()) - 1);
    }

    private static TransactionType readType() {
        while (true) {
            String value = readRequired("ประเภท (1=รายรับ, 2=รายจ่าย): ");
            if (value.equals("1")) return TransactionType.INCOME;
            if (value.equals("2")) return TransactionType.EXPENSE;
            message("กรุณาเลือก 1 หรือ 2");
        }
    }

    private static TransactionType readOptionalType(String prompt) {
        String value = readOptional(prompt);
        if (value.equals("รายรับ") || value.equals("1") || value.equalsIgnoreCase("income")) return TransactionType.INCOME;
        if (value.equals("รายจ่าย") || value.equals("2") || value.equalsIgnoreCase("expense")) return TransactionType.EXPENSE;
        return null;
    }

    private static BigDecimal readPositiveAmount(String prompt) {
        while (true) {
            try {
                BigDecimal amount = new BigDecimal(readRequired(prompt)).setScale(2, RoundingMode.HALF_UP);
                if (amount.compareTo(BigDecimal.ZERO) > 0) return amount;
            } catch (NumberFormatException ignored) { }
            message("จำนวนเงินต้องเป็นตัวเลขที่มากกว่า 0");
        }
    }

    private static LocalDate readDateOrToday(String prompt) {
        while (true) {
            String value = readOptional(prompt);
            if (value.isBlank()) return LocalDate.now();
            try { return LocalDate.parse(value); }
            catch (DateTimeParseException exception) { message("รูปแบบวันที่ไม่ถูกต้อง ตัวอย่าง 2026-12-16"); }
        }
    }

    private static LocalDate readOptionalDate(String prompt) {
        while (true) {
            String value = readOptional(prompt);
            if (value.isBlank()) return null;
            try { return LocalDate.parse(value); }
            catch (DateTimeParseException exception) { message("รูปแบบวันที่ไม่ถูกต้อง"); }
        }
    }

    private static YearMonth readMonth() {
        while (true) {
            String value = readRequired("เดือน (yyyy-MM): ");
            try { return YearMonth.parse(value); }
            catch (DateTimeParseException exception) { message("รูปแบบเดือนไม่ถูกต้อง ตัวอย่าง 2026-12"); }
        }
    }

    private static int readInt(String prompt, int min, int max) {
        while (true) {
            try {
                int value = Integer.parseInt(readRequired(prompt));
                if (value >= min && value <= max) return value;
            } catch (NumberFormatException ignored) { }
            message("กรุณาเลือกหมายเลขระหว่าง " + min + " ถึง " + max);
        }
    }

    private static String readRequired(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = INPUT.nextLine().trim();
            if (!value.isBlank()) return value;
            message("กรุณากรอกข้อมูล");
        }
    }

    private static String readOptional(String prompt) {
        System.out.print(prompt);
        return INPUT.nextLine().trim();
    }

    private static BigDecimal totalOf(List<TransactionRecord> transactions, TransactionType type) {
        return transactions.stream().filter(item -> item.type == type).map(item -> item.amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String categoryName(String categoryId) {
        return currentUser.categories.stream().filter(category -> category.id.equals(categoryId)).map(category -> category.name).findFirst().orElse("ไม่ระบุ");
    }

    private static String typeLabel(TransactionType type) { return type == TransactionType.INCOME ? "รายรับ" : "รายจ่าย"; }
    private static String money(BigDecimal amount) { return amount.setScale(2, RoundingMode.HALF_UP) + " บาท"; }
    private static void message(String text) { System.out.println("\n" + text); }

    private static void seedCategories(User user) {
        user.categories.add(new Category(UUID.randomUUID().toString(), "อาหาร", TransactionType.EXPENSE));
        user.categories.add(new Category(UUID.randomUUID().toString(), "เดินทาง", TransactionType.EXPENSE));
        user.categories.add(new Category(UUID.randomUUID().toString(), "ช้อปปิ้ง", TransactionType.EXPENSE));
        user.categories.add(new Category(UUID.randomUUID().toString(), "บิลและสาธารณูปโภค", TransactionType.EXPENSE));
        user.categories.add(new Category(UUID.randomUUID().toString(), "เงินเดือน", TransactionType.INCOME));
        user.categories.add(new Category(UUID.randomUUID().toString(), "รายได้เสริม", TransactionType.INCOME));
        user.categories.add(new Category(UUID.randomUUID().toString(), "อื่น ๆ", TransactionType.EXPENSE));
    }

    private static Database loadDatabase() {
        if (!Files.exists(DATA_FILE)) return new Database();
        try (ObjectInputStream input = new ObjectInputStream(Files.newInputStream(DATA_FILE))) {
            return (Database) input.readObject();
        } catch (IOException | ClassNotFoundException exception) {
            System.out.println("ไม่สามารถอ่านฐานข้อมูลเดิม เริ่มฐานข้อมูลใหม่");
            return new Database();
        }
    }

    private static void saveDatabase() {
        try (ObjectOutputStream output = new ObjectOutputStream(Files.newOutputStream(DATA_FILE))) {
            output.writeObject(DATABASE);
        } catch (IOException exception) {
            System.out.println("ไม่สามารถบันทึกข้อมูล: " + exception.getMessage());
        }
    }

    private enum TransactionType { INCOME, EXPENSE }

    private static final class Database implements Serializable {
        private static final long serialVersionUID = 1L;
        private final List<User> users = new ArrayList<>();
    }

    private static final class User implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String id;
        private final String name;
        private final String email;
        private final String passwordHash;
        private final String passwordSalt;
        private final List<Category> categories = new ArrayList<>();
        private final List<TransactionRecord> transactions = new ArrayList<>();

        private User(String id, String name, String email, String passwordHash, String passwordSalt) {
            this.id = id; this.name = name; this.email = email; this.passwordHash = passwordHash; this.passwordSalt = passwordSalt;
        }
    }

    private static final class Category implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String id;
        private final String name;
        private final TransactionType type;

        private Category(String id, String name, TransactionType type) { this.id = id; this.name = name; this.type = type; }
    }

    private static final class TransactionRecord implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String id;
        private TransactionType type;
        private BigDecimal amount;
        private String categoryId;
        private String description;
        private LocalDate date;
        private final long createdAt = System.currentTimeMillis();

        private TransactionRecord(String id, TransactionType type, BigDecimal amount, String categoryId, String description, LocalDate date) {
            this.id = id; this.type = type; this.amount = amount; this.categoryId = categoryId; this.description = description; this.date = date;
        }
    }

    private record CategoryTotal(String name, BigDecimal total) { }

    private static final class Passwords {
        private static final SecureRandom RANDOM = new SecureRandom();
        private static final int ITERATIONS = 65_536;

        private static String newSalt() {
            byte[] bytes = new byte[16]; RANDOM.nextBytes(bytes); return Base64.getEncoder().encodeToString(bytes);
        }

        private static String hash(String password, String saltText) {
            try {
                byte[] salt = Base64.getDecoder().decode(saltText);
                KeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256);
                byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
                spec = null;
                return Base64.getEncoder().encodeToString(hash);
            } catch (NoSuchAlgorithmException | InvalidKeySpecException exception) {
                throw new IllegalStateException("ระบบเข้ารหัสรหัสผ่านไม่พร้อมใช้งาน", exception);
            }
        }

        private static boolean matches(String password, String expectedHash, String salt) {
            return MessageDigest.isEqual(hash(password, salt).getBytes(StandardCharsets.UTF_8), expectedHash.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static final class ExitProgram extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
