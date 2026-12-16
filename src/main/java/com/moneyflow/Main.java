package com.moneyflow;

import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

public class Main extends Application {
    private static final Path DATA_FILE = Path.of(System.getProperty("user.home"), ".moneyflow", "data.bin");
    private final Store store = loadStore();
    private User currentUser;
    private Stage stage;
    private BorderPane appRoot;
    private Node content;

    @Override
    public void start(Stage primaryStage) {
        stage = primaryStage;
        stage.setTitle("MoneyFlow - ตัวจัดการการเงิน");
        showLogin();
    }

    private void showLogin() {
        VBox login = new VBox(14);
        login.getStyleClass().add("auth-card");
        login.setMaxWidth(390);
        Label brand = new Label("MoneyFlow"); brand.getStyleClass().add("brand");
        Label subtitle = new Label("จัดการรายรับรายจ่ายของคุณ"); subtitle.getStyleClass().add("subtitle");
        TextField email = new TextField(); email.setPromptText("อีเมล");
        PasswordField password = new PasswordField(); password.setPromptText("รหัสผ่าน");
        Label message = new Label(); message.getStyleClass().add("error");
        Button loginButton = new Button("เข้าสู่ระบบ"); loginButton.getStyleClass().add("primary-button"); loginButton.setMaxWidth(Double.MAX_VALUE);
        Button registerButton = new Button("สมัครสมาชิกใหม่"); registerButton.getStyleClass().add("secondary-button"); registerButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.setOnAction(event -> {
            User user = store.users.stream().filter(item -> item.email.equalsIgnoreCase(email.getText().trim())).findFirst().orElse(null);
            if (user != null && verify(password.getText(), user.passwordHash, user.salt)) { currentUser = user; showApp(); }
            else message.setText("อีเมลหรือรหัสผ่านไม่ถูกต้อง");
        });
        registerButton.setOnAction(event -> showRegister());
        login.getChildren().addAll(brand, subtitle, new Separator(), new Label("อีเมล"), email, new Label("รหัสผ่าน"), password, message, loginButton, registerButton);
        StackPane root = new StackPane(login); root.setPadding(new Insets(30)); root.setStyle("-fx-background-color: #f8fafc;");
        stage.setScene(styled(new Scene(root, 520, 540))); stage.show();
    }

    private void showRegister() {
        VBox form = new VBox(14); form.getStyleClass().add("auth-card"); form.setMaxWidth(390);
        Label brand = new Label("สร้างบัญชี MoneyFlow"); brand.getStyleClass().add("brand");
        TextField name = new TextField(); name.setPromptText("ชื่อ"); TextField email = new TextField(); email.setPromptText("อีเมล"); PasswordField password = new PasswordField(); password.setPromptText("รหัสผ่านอย่างน้อย 6 ตัวอักษร"); Label message = new Label(); message.getStyleClass().add("error");
        Button create = new Button("สร้างบัญชี"); create.getStyleClass().add("primary-button"); create.setMaxWidth(Double.MAX_VALUE); Button back = new Button("กลับไปเข้าสู่ระบบ"); back.getStyleClass().add("secondary-button"); back.setMaxWidth(Double.MAX_VALUE);
        create.setOnAction(event -> { String mail = email.getText().trim().toLowerCase(Locale.ROOT); if (name.getText().isBlank() || mail.isBlank() || password.getText().length() < 6) { message.setText("กรุณากรอกข้อมูลให้ครบ และรหัสผ่านอย่างน้อย 6 ตัวอักษร"); return; } if (store.users.stream().anyMatch(user -> user.email.equalsIgnoreCase(mail))) { message.setText("อีเมลนี้ถูกใช้งานแล้ว"); return; } String salt = newSalt(); User user = new User(UUID.randomUUID().toString(), name.getText().trim(), mail, hash(password.getText(), salt), salt); seedCategories(user); store.users.add(user); saveStore(); currentUser = user; showApp(); });
        back.setOnAction(event -> showLogin()); form.getChildren().addAll(brand, new Label("ชื่อ"), name, new Label("อีเมล"), email, new Label("รหัสผ่าน"), password, message, create, back);
        StackPane root = new StackPane(form); root.setPadding(new Insets(30)); root.setStyle("-fx-background-color: #f8fafc;"); stage.setScene(styled(new Scene(root, 520, 590)));
    }

    private void showApp() {
        appRoot = new BorderPane(); appRoot.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/styles.css")).toExternalForm());
        VBox sidebar = new VBox(8); sidebar.getStyleClass().add("sidebar"); sidebar.setPrefWidth(190);
        Label brand = new Label("MoneyFlow"); brand.getStyleClass().add("brand"); sidebar.getChildren().add(brand);
        Button dashboard = nav("ภาพรวม", this::showDashboard); Button transactions = nav("ธุรกรรม", this::showTransactions); Button categories = nav("หมวดหมู่", this::showCategories); Button reports = nav("รายงาน", this::showReports);
        Region spacer = new Region(); VBox.setVgrow(spacer, Priority.ALWAYS); Button logout = nav("ออกจากระบบ", () -> { currentUser = null; showLogin(); }); sidebar.getChildren().addAll(dashboard, transactions, categories, reports, spacer, logout);
        HBox top = new HBox(12); top.getStyleClass().add("topbar"); top.setAlignment(Pos.CENTER_RIGHT); Label user = new Label("ผู้ใช้: " + currentUser.name); top.getChildren().add(user);
        appRoot.setLeft(sidebar); appRoot.setTop(top); showDashboard(); stage.setScene(new Scene(appRoot, 1180, 760)); stage.show();
    }

    private Button nav(String text, Runnable action) { Button button = new Button(text); button.getStyleClass().add("nav-button"); button.setMaxWidth(Double.MAX_VALUE); button.setOnAction(event -> action.run()); return button; }
    private Scene styled(Scene scene) { scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/styles.css")).toExternalForm()); return scene; }

    private void showDashboard() {
        VBox page = page("ภาพรวมการเงิน", "สวัสดี, " + currentUser.name);
        BigDecimal income = total(Type.INCOME), expense = total(Type.EXPENSE);
        GridPane cards = new GridPane(); cards.setHgap(14); cards.setVgap(14); cards.add(card("รายรับทั้งหมด", money(income), "income"), 0, 0); cards.add(card("รายจ่ายทั้งหมด", money(expense), "expense"), 1, 0); cards.add(card("คงเหลือ", money(income.subtract(expense)), ""), 2, 0); cards.add(card("จำนวนธุรกรรม", String.valueOf(currentUser.transactions.size()), ""), 3, 0);
        HBox.setHgrow(cards, Priority.ALWAYS);
        VBox recent = new VBox(8); recent.getStyleClass().add("panel"); Label title = new Label("ธุรกรรมล่าสุด"); title.getStyleClass().add("section-title"); recent.getChildren().add(title);
        currentUser.transactions.stream().sorted(Comparator.comparing((Transaction item) -> item.date).reversed()).limit(6).forEach(item -> recent.getChildren().add(new Label(item.date + " | " + typeLabel(item.type) + " | " + categoryName(item.categoryId) + " | " + money(item.amount) + " | " + item.description)));
        if (recent.getChildren().size() == 1) recent.getChildren().add(new Label("ยังไม่มีธุรกรรม"));
        page.getChildren().addAll(cards, recent); setContent(page);
    }

    private VBox page(String eyebrow, String title) { VBox page = new VBox(18); page.getStyleClass().add("page"); Label small = new Label(eyebrow); small.getStyleClass().add("subtitle"); Label heading = new Label(title); heading.getStyleClass().add("title"); page.getChildren().addAll(small, heading); return page; }
    private VBox card(String label, String value, String style) { VBox box = new VBox(9); box.getStyleClass().add("card"); Label l = new Label(label); l.getStyleClass().add("card-label"); Label v = new Label(value); v.getStyleClass().addAll("card-value", style); box.getChildren().addAll(l, v); box.setPrefWidth(210); return box; }
    private void setContent(Node node) { content = node; appRoot.setCenter(content); }

    private void showTransactions() {
        VBox page = page("จัดการข้อมูล", "ธุรกรรม"); GridPane form = new GridPane(); form.getStyleClass().add("panel"); form.setHgap(12); form.setVgap(10);
        ComboBox<Type> type = new ComboBox<>(FXCollections.observableArrayList(Type.values())); type.setValue(Type.EXPENSE); ComboBox<Category> category = new ComboBox<>(); refreshCategories(category, type.getValue()); type.setOnAction(event -> refreshCategories(category, type.getValue())); TextField amount = new TextField(); amount.setPromptText("0.00"); DatePicker date = new DatePicker(LocalDate.now()); TextField description = new TextField(); description.setPromptText("เช่น ค่าอาหารกลางวัน"); Button save = new Button("บันทึกรายการ"); save.getStyleClass().add("primary-button");
        form.add(new Label("ประเภท"), 0, 0); form.add(type, 0, 1); form.add(new Label("จำนวนเงิน"), 1, 0); form.add(amount, 1, 1); form.add(new Label("หมวดหมู่"), 2, 0); form.add(category, 2, 1); form.add(new Label("วันที่"), 3, 0); form.add(date, 3, 1); form.add(new Label("รายละเอียด"), 0, 2); form.add(description, 0, 3, 3, 1); form.add(save, 3, 3);
        TableView<Transaction> table = transactionTable(); table.setPrefHeight(430); Button edit = new Button("แก้ไขรายการ"); edit.getStyleClass().add("secondary-button"); Button delete = new Button("ลบรายการ"); delete.getStyleClass().add("danger-button");
        save.setOnAction(event -> { try { BigDecimal value = new BigDecimal(amount.getText().trim()); if (value.signum() <= 0 || category.getValue() == null) throw new NumberFormatException(); currentUser.transactions.add(new Transaction(UUID.randomUUID().toString(), type.getValue(), value, category.getValue().id, description.getText().trim(), date.getValue())); saveStore(); amount.clear(); description.clear(); table.setItems(transactionItems()); showDashboard(); showTransactions(); } catch (Exception error) { alert("ข้อมูลไม่ถูกต้อง", "กรุณาตรวจสอบจำนวนเงิน หมวดหมู่ และวันที่"); } });
        edit.setOnAction(event -> editTransaction(table.getSelectionModel().getSelectedItem(), table));
        delete.setOnAction(event -> { Transaction selected = table.getSelectionModel().getSelectedItem(); if (selected == null) return; currentUser.transactions.remove(selected); saveStore(); table.setItems(transactionItems()); });
        HBox actions = new HBox(10, edit, delete); page.getChildren().addAll(form, table, actions); setContent(page);
    }

    private void editTransaction(Transaction item, TableView<Transaction> table) {
        if (item == null) return;
        Dialog<ButtonType> dialog = new Dialog<>(); dialog.setTitle("แก้ไขรายการ"); dialog.setHeaderText("แก้ไขข้อมูลธุรกรรม");
        GridPane grid = new GridPane(); grid.setHgap(10); grid.setVgap(10); grid.setPadding(new Insets(10));
        ComboBox<Type> type = new ComboBox<>(FXCollections.observableArrayList(Type.values())); type.setValue(item.type); TextField amount = new TextField(item.amount.toPlainString()); DatePicker date = new DatePicker(item.date); TextField description = new TextField(item.description); ComboBox<Category> category = new ComboBox<>(); refreshCategories(category, item.type); category.getItems().stream().filter(value -> value.id.equals(item.categoryId)).findFirst().ifPresent(category::setValue); type.setOnAction(event -> refreshCategories(category, type.getValue()));
        grid.addRow(0, new Label("ประเภท"), type); grid.addRow(1, new Label("จำนวนเงิน"), amount); grid.addRow(2, new Label("หมวดหมู่"), category); grid.addRow(3, new Label("วันที่"), date); grid.addRow(4, new Label("รายละเอียด"), description);
        dialog.getDialogPane().setContent(grid); dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.showAndWait().ifPresent(result -> { if (result != ButtonType.OK) return; try { BigDecimal value = new BigDecimal(amount.getText().trim()); if (value.signum() <= 0 || category.getValue() == null || date.getValue() == null) throw new NumberFormatException(); item.type = type.getValue(); item.amount = value; item.categoryId = category.getValue().id; item.date = date.getValue(); item.description = description.getText().trim(); saveStore(); table.setItems(transactionItems()); } catch (Exception error) { alert("ข้อมูลไม่ถูกต้อง", "กรุณาตรวจสอบข้อมูลที่แก้ไข"); } });
    }

    private TableView<Transaction> transactionTable() {
        TableView<Transaction> table = new TableView<>(transactionItems());
        TableColumn<Transaction, String> date = col("วันที่", item -> item.date.toString(), 120); TableColumn<Transaction, String> type = col("ประเภท", item -> typeLabel(item.type), 100); TableColumn<Transaction, String> category = col("หมวดหมู่", item -> categoryName(item.categoryId), 160); TableColumn<Transaction, String> amount = col("จำนวนเงิน", item -> money(item.amount), 130); TableColumn<Transaction, String> description = col("รายละเอียด", item -> item.description, 260); table.getColumns().addAll(date, type, category, amount, description); return table;
    }
    private TableColumn<Transaction, String> col(String name, java.util.function.Function<Transaction, String> value, double width) { TableColumn<Transaction, String> column = new TableColumn<>(name); column.setPrefWidth(width); column.setCellValueFactory(data -> new SimpleStringProperty(value.apply(data.getValue()))); return column; }
    private ObservableList<Transaction> transactionItems() { return FXCollections.observableArrayList(currentUser.transactions.stream().sorted(Comparator.comparing((Transaction item) -> item.date).reversed()).collect(Collectors.toList())); }

    private void showCategories() {
        VBox page = page("ปรับให้เหมาะกับคุณ", "หมวดหมู่"); HBox add = new HBox(10); add.getStyleClass().add("panel"); TextField name = new TextField(); name.setPromptText("ชื่อหมวดหมู่"); ComboBox<Type> type = new ComboBox<>(FXCollections.observableArrayList(Type.values())); type.setValue(Type.EXPENSE); Button addButton = new Button("เพิ่มหมวดหมู่"); addButton.getStyleClass().add("primary-button"); ListView<Category> list = new ListView<>(FXCollections.observableArrayList(currentUser.categories)); Button delete = new Button("ลบหมวดหมู่ที่เลือก"); delete.getStyleClass().add("danger-button"); add.getChildren().addAll(name, type, addButton);
        addButton.setOnAction(event -> { if (name.getText().isBlank()) return; currentUser.categories.add(new Category(UUID.randomUUID().toString(), name.getText().trim(), type.getValue())); saveStore(); name.clear(); list.setItems(FXCollections.observableArrayList(currentUser.categories)); }); delete.setOnAction(event -> { Category selected = list.getSelectionModel().getSelectedItem(); if (selected == null || currentUser.transactions.stream().anyMatch(item -> item.categoryId.equals(selected.id))) { alert("ลบไม่ได้", "หมวดหมู่นี้อาจถูกใช้งานอยู่"); return; } currentUser.categories.remove(selected); saveStore(); list.setItems(FXCollections.observableArrayList(currentUser.categories)); }); page.getChildren().addAll(add, list, delete); setContent(page);
    }

    private void showReports() {
        VBox page = page("วิเคราะห์การเงิน", "รายงานประจำเดือน"); HBox controls = new HBox(10); controls.getStyleClass().add("panel"); TextField month = new TextField(YearMonth.now().toString()); Button generate = new Button("สร้างรายงาน"); generate.getStyleClass().add("primary-button"); Button export = new Button("Export CSV"); export.getStyleClass().add("secondary-button"); Label summary = new Label(); ListView<String> breakdown = new ListView<>(); controls.getChildren().addAll(new Label("เดือน (yyyy-MM)"), month, generate, export);
        Runnable report = () -> { try { YearMonth selected = YearMonth.parse(month.getText().trim()); List<Transaction> items = currentUser.transactions.stream().filter(item -> YearMonth.from(item.date).equals(selected)).toList(); BigDecimal income = total(items, Type.INCOME), expense = total(items, Type.EXPENSE); summary.setText("รายรับ: " + money(income) + "    รายจ่าย: " + money(expense) + "    คงเหลือ: " + money(income.subtract(expense))); Map<String, BigDecimal> map = new HashMap<>(); items.stream().filter(item -> item.type == Type.EXPENSE).forEach(item -> map.merge(categoryName(item.categoryId), item.amount, BigDecimal::add)); breakdown.setItems(FXCollections.observableArrayList(map.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()).map(item -> item.getKey() + " : " + money(item.getValue())).toList())); } catch (Exception error) { alert("รูปแบบเดือนไม่ถูกต้อง", "ใช้รูปแบบ yyyy-MM เช่น 2026-12"); } }; generate.setOnAction(event -> report.run()); export.setOnAction(event -> { report.run(); try { YearMonth selected = YearMonth.parse(month.getText().trim()); Path file = Path.of("moneyflow-report-" + selected + ".csv"); List<String> lines = new ArrayList<>(); lines.add("วันที่,รายละเอียด,หมวดหมู่,ประเภท,จำนวนเงิน"); currentUser.transactions.stream().filter(item -> YearMonth.from(item.date).equals(selected)).forEach(item -> lines.add(String.join(",", csv(item.date), csv(item.description), csv(categoryName(item.categoryId)), csv(typeLabel(item.type)), csv(item.amount)))); Files.write(file, lines, StandardCharsets.UTF_8); alert("ส่งออกสำเร็จ", file.toAbsolutePath().toString()); } catch (Exception error) { alert("ส่งออกไม่สำเร็จ", error.getMessage()); } }); page.getChildren().addAll(controls, summary, breakdown); report.run(); setContent(page);
    }

    private void refreshCategories(ComboBox<Category> box, Type type) { box.setItems(FXCollections.observableArrayList(currentUser.categories.stream().filter(item -> item.type == type).toList())); if (!box.getItems().isEmpty()) box.setValue(box.getItems().get(0)); }
    private BigDecimal total(Type type) { return total(currentUser.transactions, type); }
    private BigDecimal total(List<Transaction> items, Type type) { return items.stream().filter(item -> item.type == type).map(item -> item.amount).reduce(BigDecimal.ZERO, BigDecimal::add); }
    private String categoryName(String id) { return currentUser.categories.stream().filter(item -> item.id.equals(id)).map(item -> item.name).findFirst().orElse("ไม่ระบุ"); }
    private String money(BigDecimal value) { return value.setScale(2, BigDecimal.ROUND_HALF_UP) + " บาท"; }
    private String typeLabel(Type type) { return type == Type.INCOME ? "รายรับ" : "รายจ่าย"; }
    private String csv(Object value) { return "\"" + String.valueOf(value).replace("\"", "\"\"") + "\""; }
    private void alert(String title, String message) { Alert alert = new Alert(Alert.AlertType.INFORMATION); alert.setTitle(title); alert.setHeaderText(null); alert.setContentText(message); alert.showAndWait(); }

    private static void seedCategories(User user) { user.categories.addAll(List.of(new Category(UUID.randomUUID().toString(), "อาหาร", Type.EXPENSE), new Category(UUID.randomUUID().toString(), "เดินทาง", Type.EXPENSE), new Category(UUID.randomUUID().toString(), "ช้อปปิ้ง", Type.EXPENSE), new Category(UUID.randomUUID().toString(), "เงินเดือน", Type.INCOME), new Category(UUID.randomUUID().toString(), "รายได้เสริม", Type.INCOME))); }
    private static Store loadStore() { try { if (Files.exists(DATA_FILE)) try (ObjectInputStream input = new ObjectInputStream(Files.newInputStream(DATA_FILE))) { return (Store) input.readObject(); } } catch (Exception ignored) { } return new Store(); }
    private void saveStore() { try { Files.createDirectories(DATA_FILE.getParent()); try (ObjectOutputStream output = new ObjectOutputStream(Files.newOutputStream(DATA_FILE))) { output.writeObject(store); } } catch (IOException exception) { alert("บันทึกไม่สำเร็จ", exception.getMessage()); } }
    private static String newSalt() { byte[] bytes = new byte[16]; new SecureRandom().nextBytes(bytes); return Base64.getEncoder().encodeToString(bytes); }
    private static String hash(String password, String salt) { try { MessageDigest digest = MessageDigest.getInstance("SHA-256"); digest.update(Base64.getDecoder().decode(salt)); return Base64.getEncoder().encodeToString(digest.digest(password.getBytes(StandardCharsets.UTF_8))); } catch (Exception exception) { throw new IllegalStateException(exception); } }
    private static boolean verify(String password, String expected, String salt) { return MessageDigest.isEqual(hash(password, salt).getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8)); }

    private enum Type { INCOME, EXPENSE }
    private static final class Store implements Serializable { private static final long serialVersionUID = 1L; private final List<User> users = new ArrayList<>(); }
    private static final class User implements Serializable { private static final long serialVersionUID = 1L; private final String id, name, email, passwordHash, salt; private final List<Category> categories = new ArrayList<>(); private final List<Transaction> transactions = new ArrayList<>(); private User(String id, String name, String email, String passwordHash, String salt) { this.id=id; this.name=name; this.email=email; this.passwordHash=passwordHash; this.salt=salt; } }
    private static final class Category implements Serializable { private static final long serialVersionUID = 1L; private final String id, name; private final Type type; private Category(String id, String name, Type type) { this.id=id; this.name=name; this.type=type; } @Override public String toString() { return name + " (" + (type == Type.INCOME ? "รายรับ" : "รายจ่าย") + ")"; } }
    private static final class Transaction implements Serializable { private static final long serialVersionUID = 1L; private final String id; private Type type; private BigDecimal amount; private String categoryId, description; private LocalDate date; private Transaction(String id, Type type, BigDecimal amount, String categoryId, String description, LocalDate date) { this.id=id; this.type=type; this.amount=amount; this.categoryId=categoryId; this.description=description; this.date=date; } }
}
