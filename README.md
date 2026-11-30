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

## 📝 Table of Contents
- [About](#about)
- [Getting Started](#getting_started)
- [Running the tests](#tests)
- [Usage](#usage)
- [Deployment](#deployment)
- [Built Using](#built_using)
- [TODO](#todo)
- [Contributing](#contributing)
- [Authors](#authors)
- [Acknowledgments](#acknowledgement)

---

## 🧐 About <a name = "about"></a>

**MMRA (Medication Management and Reminder Assistant)** là hệ thống hỗ trợ người dùng quản lý danh sách thuốc cá nhân, thiết lập lịch uống thuốc linh hoạt và theo dõi mức độ tuân thủ điều trị hằng ngày. Ứng dụng được thiết kế thân thiện cho **người lớn tuổi**, **người phải sử dụng nhiều loại thuốc theo lịch** và **người thân / người chăm sóc (Caregiver)** muốn theo dõi tình trạng uống thuốc từ xa.

Hệ thống bao gồm ứng dụng di động Android (`app/`), máy chủ REST API (`backend/`), cổng quản trị Web Admin (`web_admin/`), bộ kiểm thử quy tắc bảo mật Firestore (`rules-tests/`) và trang hỗ trợ người dùng tĩnh (`docs/`):

- **Nhận diện & quản lý thuốc**: Chụp ảnh hoặc chọn ảnh vỏ hộp thuốc để cắt vùng tên thuốc, trích xuất văn bản bằng ML Kit OCR và đối chiếu với nguồn dữ liệu Cục Quản lý Dược Việt Nam, openFDA, Health Canada DPD cũng như danh mục chuẩn hóa nội bộ.
- **Nhắc nhở thông minh & lịch sử tuân thủ**: Lập lịch theo khung giờ, tần suất lặp và hướng dẫn trước/sau ăn; báo thức chính xác qua `AlarmManager` kèm thao tác nhanh *Đã uống*, *Nhắc lại* và *Bỏ qua*.
- **Kết nối gia đình (Family & Caregiver)**: Liên kết tài khoản qua mã QR hoặc mã mời 32 ký tự một lần; chủ sở hữu lịch toàn quyền bật/tắt 3 quyền chia sẻ (*Xem lịch uống thuốc*, *Xem trạng thái liều*, *Nhận cảnh báo trễ liều*); người chăm sóc có thể theo dõi tiến độ và gửi lời nhắc trực tiếp qua Firebase Cloud Messaging (FCM).
- **Tài khoản, trợ năng & Web Admin**: Hỗ trợ đăng nhập Email/Google/SĐT, quên mật khẩu qua OTP, chế độ chữ lớn – đọc giọng nói, quy trình yêu cầu xóa tài khoản và giao diện Web Admin quản lý danh mục thuốc dùng chung kèm nhật ký kiểm toán (`adminAuditLogs`).

![MMRA - Sơ đồ luồng hoạt động hệ thống](docs/images/mmra-system-flow.png)

---

## 🏁 Getting Started <a name = "getting_started"></a>

Hướng dẫn dưới đây giúp bạn thiết lập và chạy bản phát triển của toàn bộ hệ thống MMRA trên máy cục bộ để phát triển và kiểm thử. Xem mục [Deployment](#deployment) để biết thông tin triển khai lên môi trường thực tế.

### Prerequisites

Cài đặt trước các công cụ sau trên máy phát triển:

- **Android Studio** (khuyến nghị bản mới hỗ trợ Android Gradle Plugin `9.4.1`, Kotlin `2.2.10`, Gradle `9.6.0`), kèm **JDK 11+** (CI sử dụng JDK 25) và **Android SDK Platform 37** (`platforms;android-37.0`).
- **Python 3.12+** và `pip` (cho FastAPI Backend).
- **Docker & Docker Compose** (khởi chạy PostgreSQL 16 và Mailpit SMTP phục vụ OTP local).
- **Node.js 20+ / 24** và `npm` (cho `web_admin/` và `rules-tests/`).
- **Firebase CLI** (tùy chọn, cần thiết nếu chạy kiểm thử `firestore.rules` với Firebase Emulator).

### Installing

1. **Clone mã nguồn dự án:**

```bash
git clone https://github.com/ntrang06/MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc.git
cd MMRA-Ung-Dung-Ho-Tro-Nhac-Nho-Uong-thuoc
```

2. **Thiết lập và chạy Backend (`backend/`):**

Tạo file cấu hình môi trường từ mẫu và điền thông tin Firebase / secret key:

```bash
cd backend
cp .env.example .env
# Trên Windows PowerShell: copy .env.example .env
```

Khởi động PostgreSQL (`127.0.0.1:5433`) và Mailpit SMTP (`127.0.0.1:1026`, giao diện web tại `http://127.0.0.1:8026`) bằng Docker Compose:

```bash
docker compose up -d
```

Tạo môi trường ảo Python, cài đặt thư viện, chạy migration Alembic và khởi động máy chủ FastAPI:

```bash
python -m venv .venv
# Windows PowerShell:
.\.venv\Scripts\Activate.ps1
# Linux / macOS:
# source .venv/bin/activate

pip install -r requirements.txt
alembic upgrade head
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
```

Sau khi chạy thành công, truy cập tài liệu OpenAPI/Swagger tại `http://127.0.0.1:8000/docs` (hoặc API đang triển khai tại [https://mmra-api.onrender.com/docs](https://mmra-api.onrender.com/docs)).

3. **Thiết lập và chạy ứng dụng Android (`app/`):**

- Mở thư mục gốc dự án bằng **Android Studio** hoặc chạy trực tiếp bằng Gradle Wrapper.
- Cấu hình Firebase phát triển đã được đặt tại `app/src/dev/google-services.json` (`mmra-dev`).
- Build và cài đặt bản `devDebug` lên thiết bị thật hoặc máy ảo qua ADB:

```bash
# Linux / macOS
./gradlew :app:installDevDebug

# Windows PowerShell
.\gradlew.bat :app:installDevDebug
```

4. **Thiết lập và chạy Web Admin (`web_admin/`):**

```bash
cd web_admin
cp .env.example .env
# Điền các biến VITE_FIREBASE_* và VITE_API_BASE_URL vào file .env
npm ci
npm run dev
```

---

## 🔧 Running the tests <a name = "tests"></a>

Hệ thống sử dụng GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) để tự động kiểm thử Backend, Android, Web Admin và quy tắc bảo mật Firestore.

### Break down into end to end tests

- **Backend Unit & API Integration Tests (`pytest`)**: Kiểm thử CRUD thuốc & idempotency, tra cứu danh mục thuốc, lịch uống/liều, quy trình Family & phân quyền, cảnh báo/nhắc thuốc FCM, quyền Admin và quy trình xóa tài khoản.

```bash
cd backend
# Thiết lập biến môi trường tối thiểu cho chế độ testing
# (Linux/macOS dùng export; Windows PowerShell dùng $env:KEY="VALUE")
APP_ENV=testing \
DATABASE_URL="postgresql+psycopg://mmra_test:unused@127.0.0.1:5432/mmra_test" \
FIREBASE_PROJECT_ID=mmra-ci-test \
OTP_PEPPER=ci-only-otp-pepper-not-for-production-123456789 \
RESET_TOKEN_PEPPER=ci-only-reset-pepper-not-for-production-123456789 \
python -m pytest -v
```

- **Android Unit Tests (`JUnit`)**: Kiểm thử cơ chế lập lịch báo thức (`MedicationAlarmSchedulerTest`), khôi phục sau khởi động lại (`MedicationBootReceiverTest`), đồng bộ nhắc nhở (`MedicationReminderSyncTest`), phân tích OCR/tra cứu (`MedicineOcrAndLookupTest`), lưu trữ & điều hướng thông báo (`LocalNotificationStoreTest`, `NotificationHelperRouteTest`) và quản lý thiết bị (`DeviceManagerTest`, `DeviceIdProviderTest`).

```bash
./gradlew :app:testDevDebugUnitTest
# Windows PowerShell: .\gradlew.bat :app:testDevDebugUnitTest
```

- **Firestore Security Rules Tests (`rules-tests/`)**: Xác minh chỉ chủ sở hữu tài khoản mới đọc được dữ liệu cá nhân, chặn ghi từ client vào collection thuốc/dữ liệu chung và chặn ghi khi tài khoản đang xóa.

```bash
cd rules-tests
npm ci
npx firebase emulators:exec --only firestore --config ../firebase.emulator.test.json "node firestore.rules.test.cjs"
```

### And coding style tests

Các bước kiểm tra cú pháp, lint và khả năng build sạch trên toàn dự án:

- **Kiểm tra cú pháp Python (`backend/`):**

```bash
cd backend
python -m compileall -q app migrations tests
```

- **Kiểm tra ESLint & TypeScript Build (`web_admin/`):**

```bash
cd web_admin
npm run lint
npm run build
```

- **Kiểm tra đóng gói APK Android (`devDebug` & `prodRelease`):**

```bash
./gradlew :app:assembleDevDebug
./gradlew :app:assembleProdRelease
```

---

## 🎈 Usage <a name="usage"></a>

1. **Khởi động & Đăng nhập**:
   - Chấp nhận chính sách quyền riêng tư khi mở app lần đầu, sau đó đăng nhập bằng Email/Mật khẩu, Google hoặc Số điện thoại.
   - Ở lần đầu tiên, chọn vai trò sử dụng (**Người uống thuốc** hoặc **Người chăm sóc**) và tùy chỉnh trợ năng (*Chữ lớn, dễ đọc* / *Hướng dẫn bằng giọng nói*).
2. **Thêm thuốc & Lập lịch uống**:
   - Tại tab **Quét thuốc**, chụp ảnh vỏ hộp thuốc hoặc chọn ảnh từ thư viện, cắt vùng chứa tên thuốc để hệ thống nhận diện OCR và gợi ý từ API; xác nhận thông tin trước khi lưu.
   - Tại tab **Thuốc** / **Lịch uống**, cấu hình liều lượng (`viên`, `gói`, `ml`, `giọt`, `liều`), các khung giờ trong ngày, ngày lặp trong tuần và hướng dẫn trước/sau bữa ăn.
3. **Theo dõi gia đình**:
   - Chủ sở hữu vào tab **Gia đình** -> **Tạo lời mời** để sinh mã QR và mã kết nối 32 ký tự (hiệu lực 24 giờ).
   - Người chăm sóc chọn **Nhập mã lời mời** -> có thể bấm **Quét mã QR** (CameraX), **Chọn ảnh QR** hoặc dán mã thủ công để chấp nhận liên kết.
   - Sau khi liên kết, chủ sở hữu bật từng quyền (*Xem lịch uống thuốc*, *Xem trạng thái liều*, *Nhận cảnh báo trễ liều*); người chăm sóc xem được tiến độ liều và gửi thông báo nhắc nhở FCM khi người thân có liều chưa uống hoặc trễ liều.
4. **Web Admin (`web_admin/`)**:
   - Tài khoản quản trị được gán custom claim `admin = true` trên Backend đăng nhập vào Web Admin để xem tổng quan hệ thống, thêm/sửa/ẩn thuốc trong `medicineCatalog` và kiểm tra nhật ký `adminAuditLogs`.

---

## 🚀 Deployment <a name = "deployment"></a>

- **Backend API (`backend/`)**:
  - Đã cung cấp [`backend/Dockerfile`](backend/Dockerfile) sử dụng `python:3.12-slim`, chạy `uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8080}` với user non-root `mmra`.
  - Hỗ trợ triển khai lên **Render** (hiện đang chạy tại `https://mmra-api.onrender.com`) hoặc **Google Cloud Run** kết hợp **Cloud SQL (PostgreSQL)** thông qua các biến `CLOUD_SQL_CONNECTION_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_NAME` và Application Default Credentials (ADC).
- **Web Admin (`web_admin/`)**:
  - Chạy `npm run build` để xuất gói tĩnh trong thư mục `web_admin/dist` và triển khai lên dịch vụ static hosting (cùng biến môi trường `VITE_API_BASE_URL` trỏ về URL Backend HTTPS).
- **Android Production Build (`app/`)**:
  - Dự án cấu hình 2 product flavor: `dev` (`com.example.project_lttbd`) và `prod` (`vn.mmra.medicationmanager`).
  - Cần cấu hình `app/src/prod/google-services.json` hợp lệ và ký bản release trước khi phát hành `.aab`/`.apk` bằng `./gradlew :app:assembleProdRelease`.
- **Trang hỗ trợ tĩnh (`docs/`)**:
  - Chứa cổng thông tin hỗ trợ người dùng ([`docs/index.html`](docs/index.html)), chính sách quyền riêng tư ([`docs/privacy-policy.html`](docs/privacy-policy.html)) và trang hướng dẫn/yêu cầu xóa tài khoản ([`docs/delete-account.html`](docs/delete-account.html)), đồng bộ cấu hình qua [`docs/config.js`](docs/config.js).

---

## ⛏️ Built Using <a name = "built_using"></a>

- [Kotlin](https://kotlinlang.org/) & [Jetpack Compose](https://developer.android.com/compose) – Ngôn ngữ & UI framework chính cho Android App (`Material 3`, `Navigation Compose`)
- [CameraX](https://developer.android.com/training/camerax), [Google ML Kit Text Recognition](https://developers.google.com/ml-kit/vision/text-recognition) & [ZXing](https://github.com/zxing/zxing) – Chụp ảnh vỏ hộp thuốc, nhận diện OCR và tạo/quét mã QR mời gia đình
- [Retrofit](https://square.github.io/retrofit/) & [OkHttp](https://square.github.io/okhttp/) – Giao tiếp REST API với Backend
- [Python 3.12](https://www.python.org/) & [FastAPI](https://fastapi.tiangolo.com/) – Xây dựng REST API Backend, xác thực phân quyền và tích hợp tra cứu thuốc (`httpx`, `Pydantic`)
- [SQLAlchemy](https://www.sqlalchemy.org/), [Alembic](https://alembic.sqlalchemy.org/) & [PostgreSQL](https://www.postgresql.org/) – Lưu trữ và quản lý migration cho dữ liệu OTP / khôi phục mật khẩu
- [Firebase](https://firebase.google.com/) – `Firebase Authentication`, `Cloud Firestore` (thuốc, lịch uống, liều, liên kết gia đình, danh mục thuốc, audit logs) và `Firebase Cloud Messaging (FCM)`
- [React](https://react.dev/), [TypeScript](https://www.typescriptlang.org/) & [Vite](https://vite.dev/) – Giao diện Web Admin quản lý danh mục thuốc dùng chung
- [Docker](https://www.docker.com/) & [GitHub Actions](https://github.com/features/actions) – Đóng gói Backend và tự động hóa kiểm thử CI

---

## 📌 TODO <a name = "todo"></a>

- Hoàn thiện luồng thử nghiệm & nghiệm thu toàn diện tính năng gửi thông báo nhắc thuốc từ người chăm sóc (FCM) trên môi trường Backend đã deploy.
- Đồng bộ hiển thị tên người dùng (`displayName`) thay thế `UID` rút gọn ở danh sách thành viên và chi tiết người thân trong phân hệ Gia đình.
- Tổng hợp tài liệu kiểm thử, kịch bản demo cuối kỳ và rà soát bản đóng gói `prodRelease`.

---

## 🤝 Contributing <a name = "contributing"></a>

Quy trình làm việc nhóm được quy định trong [docs/MMRA_SHARED_CONTRACT_V1.md](docs/MMRA_SHARED_CONTRACT_V1.md):

1. Cập nhật nhánh `main` mới nhất trước khi tách nhánh công việc (`feature/<ten-tinh-nang>`).
2. Commit thay đổi gọn theo từng phần, kiểm tra `git status` để không đưa file khóa bí mật (`local.properties`, `.env`, service account JSON) lên Git.
3. Chạy kiểm thử và build kiểm tra ở local trước khi tạo Pull Request vào `main`.

---

## ✍️ Authors <a name = "authors"></a>

- **GVHD**: **Trương Quang Tuấn** – Giảng viên hướng dẫn môn học Lập trình Thiết bị Di động
- **Bùi Ngọc Trang** (`079306029517`) – [@ntrang06](https://github.com/ntrang06) – Trang chủ, Quản lý thuốc, Lịch uống thuốc cá nhân, Kiến trúc Backend lõi & Triển khai hệ thống
- **Thái Thanh Trúc** (`084306002719`) – [@tructt2719-tech](https://github.com/tructt2719-tech) – Xác thực, Thiết lập ban đầu, Quản lý tài khoản, Trợ năng & Web Admin
- **Đặng Phạm Gia Huy** (`052206007572`) – Quét nhận diện vỏ hộp thuốc (CameraX/ML Kit OCR), Tra cứu thuốc, Hệ thống nhắc nhở/thông báo & Quản lý Gia đình

---

## 🎉 Acknowledgements <a name = "acknowledgement"></a>

- [Cục Quản lý Dược – Bộ Y tế Việt Nam](https://dichvucong.dav.gov.vn/), [openFDA](https://open.fda.gov/) và [Health Canada DPD](https://health-products.canada.ca/api/documentation/dpd-documentation-en.html) – Nguồn dữ liệu tham chiếu phục vụ chức năng tra cứu thông tin thuốc
- Cộng đồng mã nguồn mở Android Jetpack, FastAPI và Firebase
