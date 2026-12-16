# MoneyFlow JavaFX Desktop

โปรเจกต์ Desktop Application ที่เขียนด้วย Java และ JavaFX โดยใช้ Maven จัดการ JavaFX dependency

## ความสามารถ

- สมัครสมาชิกและเข้าสู่ระบบ
- Dashboard สรุปรายรับ รายจ่าย คงเหลือ
- เพิ่ม แก้ไข และลบธุรกรรม
- หมวดหมู่รายรับ/รายจ่าย
- รายงานรายเดือนและ Export CSV
- เก็บข้อมูลถาวรไว้ที่ `%USERPROFILE%\.moneyflow\data.bin`

## รันโปรแกรม

เปิด PowerShell แล้วใช้คำสั่ง:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-27.0.1.1"
cd "D:\Java for business\MoneyFlow"
& "C:\Users\takky\tools\apache-maven-3.9.11\bin\mvn.cmd" javafx:run
```

## สร้างไฟล์ JAR

```powershell
& "C:\Users\takky\tools\apache-maven-3.9.11\bin\mvn.cmd" clean package
```

ไฟล์จะอยู่ในโฟลเดอร์ `target`

## เปิดเป็นไฟล์ EXE

สร้างตัวรันด้วยคำสั่ง:

```powershell
cd "D:\Java for business\MoneyFlow"
& "C:\Program Files\Java\jdk-27.0.1.1\bin\jpackage.exe" --type app-image --name MoneyFlow --dest dist --input package-input --main-jar moneyflow-desktop-1.0.0.jar --main-class com.moneyflow.Main --module-path package-input\lib --add-modules javafx.controls,javafx.graphics,javafx.base --java-options "-Dfile.encoding=UTF-8"
```

จากนั้นเปิดไฟล์:

```text
dist\MoneyFlow\MoneyFlow.exe
```

ต้องเก็บโฟลเดอร์ `dist\MoneyFlow` ไว้ทั้งโฟลเดอร์ เพราะตัว `.exe` ใช้ JavaFX Runtime ที่อยู่ภายในโฟลเดอร์เดียวกัน ไฟล์ ZIP สำหรับย้ายเครื่องอยู่ที่ `MoneyFlow-Desktop.zip`

## หมายเหตุ

ระบบ Login และข้อมูลในรุ่นนี้เป็น Local Desktop Application ข้อมูลยังไม่ได้ใช้ PostgreSQL หรือระบบผู้ใช้หลายเครื่อง หากจะนำไปใช้จริงควรแยก Service/Repository และเปลี่ยนฐานข้อมูลเป็น SQLite หรือ PostgreSQL
