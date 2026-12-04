<p align="center">
  <a href="https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc" rel="noopener">
    <img width="360" src="app/src/main/res/drawable/care_illustration.png" alt="MMRA Project Illustration">
  </a>
</p>

<h3 align="center">MMRA – Medication Management and Reminder Assistant</h3>

<div align="center">

  [![Status](https://img.shields.io/badge/status-active-success.svg)](https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc)
  [![MMRA CI](https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc/actions/workflows/ci.yml/badge.svg)](https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc/actions/workflows/ci.yml)
  [![GitHub Issues](https://img.shields.io/github/issues/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc.svg)](https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc/issues)
  [![GitHub Pull Requests](https://img.shields.io/github/issues-pr/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc.svg)](https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc/pulls)
  [![Platform](https://img.shields.io/badge/platform-Android%20%7C%20FastAPI%20%7C%20React-0f5b51.svg)](#built_using)

</div>

---

<p align="center">
  Ứng dụng di động hỗ trợ quản lý thuốc, quét nhận diện bao bì thuốc (OCR), nhắc nhở uống thuốc đúng giờ và kết nối người thân theo dõi sức khỏe gia đình.<br>
  <strong>Đồ án môn học: Lập trình Thiết bị Di động – Nhóm J</strong>
</p>

## ✍️ Authors <a name = "authors"></a>

- **GVHD**: **Trương Quang Tuấn** – Giảng viên hướng dẫn môn học Lập trình Thiết bị Di động
- **Bùi Ngọc Trang** (`079306029517`) – [@ntrang06](https://github.com/ntrang06)
- **Thái Thanh Trúc** (`084306002719`) – [@tructt2719-tech](https://github.com/tructt2719-tech) 
- **Đặng Phạm Gia Huy** (`052206007572`) – [@Dpghmusic3156](https://github.com/Dpghmusic3156) 

---

## 1. Giới thiệu

**MMRA (Medication Management and Reminder Assistant)** là hệ thống hỗ trợ người dùng quản lý thuốc cá nhân, thiết lập lịch uống thuốc, nhận thông báo nhắc nhở và theo dõi lịch sử sử dụng thuốc.

Ứng dụng hướng đến người lớn tuổi, người có nhu cầu uống thuốc thường xuyên và người thân hỗ trợ chăm sóc.

Dự án được phát triển và hoàn thiện dựa trên mã nguồn ứng dụng MMRA, phục vụ môn **Đồ án thực tế Công nghệ phần mềm**.

Hệ thống gồm ứng dụng Android, Web Admin, Backend API và cơ sở dữ liệu.

## 2. Chức năng chính

### 2.1. Ứng dụng Android

- Đăng nhập bằng Email/Mật khẩu và Google.
- Quản lý thông tin tài khoản cá nhân.
- Thêm, xem, sửa và xóa thuốc.
- Tạo và quản lý lịch uống thuốc.
- Nhắc nhở uống thuốc bằng thông báo.
- Xác nhận đã uống, nhắc lại hoặc bỏ qua liều.
- Theo dõi lịch sử uống thuốc.
- Quét và tra cứu thuốc bằng hình ảnh (OCR).
- Liên kết người thân bằng mã lời mời.
- Điều chỉnh cỡ chữ và hỗ trợ hướng dẫn bằng giọng nói.

### 2.2. Web Admin

- Đăng nhập tài khoản quản trị.
- Quản lý danh mục thuốc dùng chung.
- Thêm, chỉnh sửa và ẩn thông tin thuốc.
- Kiểm tra quyền truy cập và nhật ký hoạt động quản trị.

### 2.3. Backend API

- Xử lý yêu cầu từ ứng dụng Android và Web Admin.
- Xác thực và phân quyền người dùng.
- Quản lý thông tin thuốc, lịch uống và liều thuốc.
- Tra cứu dữ liệu thuốc.
- Xử lý các chức năng liên kết gia đình.
- Kết nối cơ sở dữ liệu và lưu trữ thông tin.

## 3. Công nghệ sử dụng

| Thành phần         | Công nghệ                              |
| ------------------ | -------------------------------------- |
| Android            | Kotlin, Jetpack Compose, Material 3    |
| Web Admin          | React, TypeScript, Vite                |
| Backend            | Python, FastAPI                        |
| Cơ sở dữ liệu      | Cloud Firestore, PostgreSQL            |
| Xác thực           | Firebase Authentication                |
| Giao tiếp API      | REST API, Retrofit, OkHttp             |
| Nhận diện thuốc    | Google ML Kit OCR, CameraX             |
| Thông báo          | AlarmManager, Firebase Cloud Messaging |
| Công cụ            | Android Studio, VS Code, Git, Docker   |
| Triển khai Backend | Render                                 |

## 4. Cấu trúc dự án

```text
DO-AN-THUC-TE-CNPM/
├── app/                 # Ứng dụng Android
├── backend/             # Backend FastAPI
├── web_admin/           # Giao diện Web Admin
├── docs/                # Tài liệu và trang hỗ trợ
├── rules-tests/         # Kiểm thử Firestore Rules
├── .github/             # GitHub Actions
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

## 5. Hướng dẫn cài đặt

### 5.1. Tải mã nguồn

```powershell
git clone https://github.com/ntrang06/DO-AN-THUC-TE-CNPM.git
cd DO-AN-THUC-TE-CNPM
```

### 5.2. Chạy Backend

Yêu cầu: Python 3.12+, Docker và cấu hình Firebase phù hợp.

```powershell
cd backend
Copy-Item .env.example .env
docker compose up -d
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
alembic upgrade head
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

Cập nhật cấu hình cần thiết trong `.env` trước khi chạy.

**Swagger API:** [http://localhost:8000/docs](http://localhost:8000/docs)

### 5.3. Chạy ứng dụng Android

Mở dự án bằng Android Studio và kết nối điện thoại Android.

Tại thư mục gốc của dự án, chạy:

```powershell
.\gradlew.bat :app:installDevDebug
```

Ứng dụng cần kết nối đến Backend và Firebase để thực hiện các chức năng có sử dụng dữ liệu trực tuyến.

### 5.4. Chạy Web Admin

Tại thư mục gốc của dự án:

```powershell
cd web_admin
Copy-Item .env.example .env
npm ci
npm run dev
```

Cấu hình các biến `VITE_FIREBASE_*` và `VITE_API_BASE_URL` trong file `.env` trước khi chạy.

## 6. Tài liệu tham khảo

- Cộng đồng mã nguồn mở Android Jetpack, FastAPI và Firebase
- [Google ML Kit](https://developers.google.com/ml-kit)
- [Cục Quản lý Dược – Bộ Y tế Việt Nam](https://dichvucong.dav.gov.vn/), [openFDA](https://open.fda.gov/) và [Health Canada DPD](https://health-products.canada.ca/api/documentation/dpd-documentation-en.html) – Nguồn dữ liệu tham chiếu phục vụ chức năng tra cứu thông tin thuốc

---
