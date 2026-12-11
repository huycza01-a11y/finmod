# KazeXor Patches

> **Ngôn ngữ / Language:** 🇻🇳 **Tiếng Việt** *(bên dưới)* · 🇬🇧 [**English**](#english)

Gói bản vá Android không cần root tương thích với [Morphe](https://morphe.software), tập trung chuyên sâu vào **4 ứng dụng Android** (**Zalo**, **Locket Widget**, **Netflix** và **Google Photos** — `378` bản vá clean-room, tinh gọn không bloat).

[Thêm vào Morphe](https://morphe.software/add-source?github=k4z3x0r/kazexor-patches) · [Hướng dẫn bản vá](docs/PATCHES.md) · [Danh mục bản vá đầy đủ](PATCHES.md) · [Cài đặt](#huong-dan-cai-dat) · [Giấy phép](#giay-phep)

## Tổng Quan

**KazeXor Patches** là bộ bản vá Android không cần root chuyên sâu theo giấy phép GPL-3.0, xây dựng trên nền tảng mở rộng clean-room nguyên bản của dự án (`shared-ui/` cùng các nhân chính sách khai báo riêng cho từng ứng dụng). Gói bản vá tập trung chiều sâu kỹ thuật vào **4 ứng dụng chủ lực** (**Zalo**, **Locket Widget**, **Netflix** và **Google Photos** — `378` bản vá tinh gọn, không bloat):

- **Nền tảng dùng chung KazeXor (`shared-ui/` & `patches/.../shared/`):** Giao diện thích ứng **Aurora X0R v4.0** & Theme Studio, bộ máy bản địa hóa Cài đặt Bản vá ngoại tuyến **222 ngôn ngữ (248 locale / 17 RTL)**, Trung tâm Hỗ trợ & Chẩn đoán tự ẩn danh PII tuyến tính `O(N)`, bộ đệm reflection không khóa (`AuroraReflectCache`), điều hướng quay lại dự đoán (`AuroraBackGuard`), bộ quét phân đoạn thực thi ELF64 (`AArch64ElfScanner`) và khiên bảo vệ thanh ghi D8 `RETURN_VOID` (`ReturnVoidSafety` / `ReturnHookSafety`).
- **4 bộ bản vá chuyên sâu kiến trúc KazeXor:** Mỗi ứng dụng đều có bộ máy mở rộng và nhân chính sách riêng (Zalo: khiên chống lừa đảo/OCR/VietQR/giảm sáng OLED, `PrismOpticsRenderer` AGSL & ghi âm cuộc gọi thuần Java; Locket: 22 studio sáng tạo gồm Camera Studio Pro 3D LUT `.cube`, Photobooth, Dual-Cam PiP, chuyển mã AVC, Wrapped ngoại tuyến & bộ máy HBC v96 một lượt; Netflix: cử chỉ vuốt kiểu MX an toàn Widevine-L1, lặp A-B, phụ đề chuẩn WCAG, Cinema Audio DSP, `NetflixPolicyBinder` & điều tiết 120Hz/60Hz theo nhiệt; Google Photos: `PhotosDeviceProfileEngine` không khóa `Auto 4K XL` cô lập codec phần cứng, `PhotosTimelineSqlRewriter` máy trạng thái hữu hạn, xóa EXIF/GPS ITU-T T.81 không suy hao & Khóa ứng dụng PBKDF2-100k).
- **Tương thích hệ sinh thái Morphe:** Biên dịch trên chuỗi công cụ [Morphe](https://morphe.software) và hỗ trợ [MicroG-RE](https://github.com/MorpheApp/MicroG-RE) không cần root.

Xem danh sách chi tiết từng bản vá tại [`PATCHES.md`](PATCHES.md) hoặc hướng dẫn phân nhóm tại [`docs/PATCHES.md`](docs/PATCHES.md).

## Điểm Khác Biệt Của KazeXor

1. **Nền Tảng Dùng Chung Thống Nhất (`shared-ui/`, ~20,5 nghìn dòng mã Java):** Cả 4 ứng dụng dùng chung bộ máy **Aurora X0R v4.0** phát triển độc lập: bộ kết xuất AGSL `RuntimeShader` độ phân giải một phần tư (`0.25x`) với cơ chế dự phòng không cấp phát bộ nhớ trên Android 8–12 (`AuroraGraphics.java`), bộ điều tiết theo nhiệt độ và ngân sách khung hình (`AuroraPerformanceGovernor.java`), mã chia sẻ giao diện `X0R1` kiểm lỗi CRC32, bộ máy bản địa hóa ngoại tuyến **222 ngôn ngữ (+26 biến thể vùng = 248 locale, 17 RTL)** (`AuroraGlobalStrings.java`, `AuroraLocaleSearchEngine.java`), bộ đệm reflection không khóa `AuroraReflectCache`, bộ quản lý cử chỉ quay lại `AuroraBackGuard` và **Trung tâm Hỗ trợ & Chẩn đoán Thông minh** tự ẩn danh PII tuyến tính `O(N)` (`AuroraRedactor.java`).
2. **Nhân Chính Sách Khai Báo Clean-Room Theo Từng Ứng Dụng:** Thay vì các hook chắp vá rời rạc phụ thuộc tên lớp bị làm rối, toàn bộ 4 ứng dụng vận hành trên kiến trúc nhân khai báo riêng (`ZaloPolicyKernel`, `LocketPolicyKernel` + `Wave9HermesRewriter`, `NetflixPolicyBinder`, `PhotosPatchKernel` + `PhotosDeviceProfileEngine`) kết hợp công tắc bật/tắt trực tiếp ngay trong ứng dụng.
3. **Gia Cố Cấu Trúc Zero-R8 & An Toàn Bytecode:** `ReturnVoidSafety.kt` và `ReturnHookSafety.kt` chặn lỗi `VerifyError` do D8 ghi đè thanh ghi trước các hook `RETURN_VOID`; `AArch64ElfScanner.kt` chỉ quét đúng phân đoạn thực thi `PT_LOAD` (`PF_X`); `ExtensionBridgeVerificationTest` xác thực mọi lời gọi cầu nối DEX từ Kotlin sang `.mpe`; và `AnimalSniffer` kiểm soát nghiêm ngặt tương thích Android API 26 trên toàn bộ gói `.mpp`.
4. **Ranh Giới Không Root & An Toàn Nghiêm Ngặt:** Không sử dụng root (`su`, Magisk, KernelSU, LSPosed/Xposed), không xin quyền xâm lấn (`SYSTEM_ALERT_WINDOW`, `WRITE_SETTINGS`, `QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`), và không vượt Widevine DRM hay Google Play Billing.

## Kiến Trúc & Tính Năng Cốt Lõi

| Ứng dụng | Tính năng nổi bật | Kiến trúc kỹ thuật KazeXor |
| :--- | :--- | :--- |
| **Cả 4 Ứng Dụng (`shared-ui`)** | Trung tâm Aurora X0R v4.0, giao diện ngoại tuyến 222 ngôn ngữ (248 locale / 17 RTL), Theme Studio `X0R1`, chẩn đoán `AuroraRedactor` | Giao diện liên ứng dụng độc lập, kết xuất AGSL `0.25x`, bộ điều tiết nhiệt, tìm kiếm ngôn ngữ ngoại tuyến, `AuroraReflectCache`, `AuroraBackGuard`, `AArch64ElfScanner` và khiên thanh ghi `ReturnVoidSafety` / `ReturnHookSafety`. |
| **Zalo** | Khiên chống lừa đảo/Punycode (`HEAD`-only chống SSRF), trích xuất thực thể ngân hàng/vận đơn ngoại tuyến, OCR ảnh + giải mã VietQR, giảm sáng đêm OLED không quyền overlay, thanh điều hướng PrismGlass AGSL, ghi âm cuộc gọi thuần Java | Kiến trúc clean-room trên `ZaloPolicyKernel` & `ZaloAckPacketPolicy`: kết xuất quang học `PrismOpticsRenderer`, ghi âm thuần Java `JavaAudioCaptureSession` (`#6`), sửa chạm Mini Chat theo delta bitmask (`#22`/`#30`), trình chọn ảnh 4 góc nhìn (`#20`), cầu nối MicroG Drive/Maps và phục hồi OAuth tiền cảnh (`#27`). |
| **Locket Widget** | 22 studio sáng tạo: Camera Studio Pro (15 bộ lọc GPU, 3D LUT `.cube`, Burst Photobooth, Đèn vòng RGB, Dual-Cam PiP, 35mm Half-Frame, CineStill 800T), chuyển mã tải lên HEVC→AVC, Wrapped & Bản đồ nhiệt ngoại tuyến, Story Card 9:16 | Kiến trúc clean-room trên `LocketPolicyKernel` & `Wave9HermesRewriter`: bộ máy HBC v96 một lượt không phụ thuộc offset, dịch vụ `LocketMediaListenerService` hợp nhất, `LocketAccentColorEngine` chuẩn WCAG, `LocketUsernameLookup` đệm TTL và hơn 35 bộ kiểm thử JUnit. |
| **Netflix** | Cử chỉ vuốt kiểu MX-Player an toàn Widevine-L1, lặp đoạn A-B, nền phụ đề tùy biến chuẩn WCAG, Cinema Audio DSP, điều tiết thông minh 120Hz Duyệt / 60Hz Phát theo nhiệt, proxy SOCKS5/HTTP theo ứng dụng, thư viện W^X clean-room `libkxguard.so` | Kiến trúc clean-room trên `NetflixPolicyBinder`, thư viện AArch64 16 KB BTI/PAC `libkxguard.so` tự phát triển (`native/kxguard/`), danh mục 263 thể loại dạng JSON (`kazexor_genre_catalog.json`), `NetflixAutoSkipper` đệm reflection và máy trạng thái xoay màn hình `NetflixRotationLock`. |
| **Google Photos** | `PhotosDeviceProfileEngine` không khóa (`Auto 4K XL` + cô lập `Media3`/`ExoPlayer`/`CameraX`/`WorkManager`), nâng giới hạn video 4K lên 10 GiB, xóa EXIF/GPS JPEG ITU-T T.81 không suy hao, 120Hz có bảo vệ nhiệt, Khóa ứng dụng PBKDF2-100k | Bộ 34 bản vá tinh gọn không bloat trên `PhotosPatchKernel`: cô lập tự động cờ thế hệ 2016–2099 xuyên suốt `Build` & cả 3 API `PackageManager`, bộ phân tích từ vựng SQLite máy trạng thái hữu hạn `PhotosTimelineSqlRewriter` và tương thích MicroG-RE. |

<a id="ung-dung-ho-tro"></a>

## Ứng Dụng Hỗ Trợ

Bảng dưới đây phản ánh **4 ứng dụng** hiện đang được phân phối trong `patches-list.json` và tự động đồng bộ mỗi khi phát hành. Xem mô tả chi tiết từng bản vá và tùy chọn tại [`PATCHES.md`](PATCHES.md) hoặc hướng dẫn phân nhóm tại [`docs/PATCHES.md`](docs/PATCHES.md).

<!-- PATCHES_START_VI -->
> **[v1.0.0-dev.1](https://github.com/huycza01-a11y/finmod/releases/tag/v1.0.0-dev.1)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`dev`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**378 bản vá** trên **4 ứng dụng**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Xem chi tiết](PATCHES.md)

| # | Ứng dụng | Số bản vá | Phiên bản | Tên gói |
|---|---|---|---|---|
| 1 | <img src="https://publicmetadata.co.uk/com.google.android.apps.photos" width="24" height="24" align="absmiddle" alt=""> [**Google Photos**](PATCHES.md#google-photos-comgoogleandroidappsphotos) | 34 | `8.3.0.1035852144` | [`com.google.android.apps.photos`](https://play.google.com/store/apps/details?id=com.google.android.apps.photos) |
| 2 | <img src="https://publicmetadata.co.uk/com.locket.Locket" width="24" height="24" align="absmiddle" alt=""> [**Locket Widget**](PATCHES.md#locket-widget-comlocketlocket) | 132 | `1.247.3` | [`com.locket.Locket`](https://play.google.com/store/apps/details?id=com.locket.Locket) |
| 3 | <img src="https://publicmetadata.co.uk/com.netflix.mediaclient" width="24" height="24" align="absmiddle" alt=""> [**Netflix**](PATCHES.md#netflix-comnetflixmediaclient) | 71 | `9.95.0 build 3 74836` | [`com.netflix.mediaclient`](https://play.google.com/store/apps/details?id=com.netflix.mediaclient) |
| 4 | <img src="https://publicmetadata.co.uk/com.zing.zalo" width="24" height="24" align="absmiddle" alt=""> [**Zalo**](PATCHES.md#zalo-comzingzalo) | 141 | `26.12.01` | [`com.zing.zalo`](https://play.google.com/store/apps/details?id=com.zing.zalo) |
<!-- PATCHES_END_VI -->

<a id="huong-dan-cai-dat"></a>

## Hướng Dẫn Cài Đặt

1. Mở **Morphe Manager → Sources → `+`** và thêm `https://github.com/k4z3x0r/kazexor-patches` (hoặc nhấn trực tiếp [Thêm vào Morphe](https://morphe.software/add-source?github=k4z3x0r/kazexor-patches)).
2. Tải tệp APK gốc chưa chỉnh sửa khớp với phiên bản đã công bố tại mục [Ứng Dụng Hỗ Trợ](#ung-dung-ho-tro) (ví dụ từ Google Play hoặc APKMirror).
3. Chọn ứng dụng trong Morphe Manager, tích chọn các bản vá mong muốn, nhấn **Patch** và cài đặt tệp APK đầu ra (không cần root). Các tính năng tùy chọn có thể bật/tắt trực tiếp trong màn hình cài đặt **Aurora X0R** ngay trong ứng dụng.
4. *(Tùy chọn)* Xác thực nguồn gốc gói phát hành bằng GitHub CLI:
   ```bash
   gh attestation verify patches-<version>.mpp --repo k4z3x0r/kazexor-patches
   ```

## Kênh Phát Hành

- **`main` (Ổn định / Stable):** Các bản phát hành `.mpp` chính thức, được xuất bản từ các pull request `dev -> main` đã qua kiểm duyệt.
- **`dev` (Phát triển / Thử nghiệm):** Nhánh tích hợp đang hoạt động, nơi tiếp nhận trước mọi thay đổi mới, cập nhật tài liệu, bản sửa lỗi và các bản dựng thử nghiệm (`v*-dev.N`). Các commit chưa phát hành trên `dev` sẽ **chưa** có trong gói `.mpp` ổn định mới nhất cho đến khi pull request `dev -> main` được hợp nhất.

## Quy Trình Phát Triển

Mọi thay đổi phát triển đều nhắm vào nhánh **`dev`** (hoặc các nhánh ngắn hạn `feature/*`, `fix/*`, `docs/*` gộp vào `dev`). Cấm commit phát triển trực tiếp hoặc force push lên `main`. Khi đẩy thay đổi lên `dev`, hệ thống tự động mở hoặc cập nhật pull request `dev -> main` thông qua `.github/workflows/open_pull_request.yml`. Bản phát hành ổn định được nâng cấp bằng cách hợp nhất pull request đó vào `main`, ưu tiên sau giai đoạn kiểm chứng 24–48 giờ trên `dev` (chỉ rút ngắn cho các bản vá lỗi khẩn cấp có lý do rõ ràng).

## Kiểm Thử & Khả Năng Tương Thích

Mọi thay đổi đều được xác thực qua biên dịch Gradle, kiểm thử đơn vị JUnit/Robolectric (`./gradlew test :patches:buildAndroid :patches:checkAndroidApi :patches:generatePatchesList`), `ExtensionBridgeVerificationTest`, kiểm tra Android API 26 bằng `AnimalSniffer`, cùng các cổng CI tự động về phân tích tĩnh/bảo mật/bản địa hóa/bytecode. Khi có sẵn APK gốc chính thức tại máy cục bộ, các bản vá còn được kiểm chứng thêm bằng Morphe CLI `--validate`, `dexdump -c`, `apksigner` và chạy thử trực tiếp trên ART Android 15 ARM64 thực tế (`scripts/art_verify_gate.py`).

**Giới hạn:** Không thể kiểm thử phần cứng mọi tổ hợp ứng dụng/phiên bản/Android-API trên từng commit; các bảng tương thích phản ánh phiên bản mục tiêu đã khai báo, và các cơ chế dự phòng thử nghiệm không khóa phiên bản có thể bị gián đoạn khi ứng dụng gốc thay đổi cách làm rối mã nguồn hoặc kiểm tra phía máy chủ. Các cơ chế kiểm tra toàn vẹn phía máy chủ (như kiểm tra SHA-1 của Google OAuth) được tôn trọng giữ nguyên thay vì vượt qua.

## Đóng Góp & Phản Hồi

- **Báo lỗi & đề xuất tính năng:** Sử dụng [Mẫu Issue của kho](https://github.com/k4z3x0r/kazexor-patches/issues/new/choose) hoặc xuất gói chẩn đoán đã ẩn danh thông tin cá nhân từ mục **Aurora X0R → Support Center** ngay trong ứng dụng.
- **Vấn đề bảo mật:** Báo cáo riêng tư qua [GitHub Security Advisories](https://github.com/k4z3x0r/kazexor-patches/security/advisories/new) (xem [`.github/SECURITY.md`](.github/SECURITY.md)).
- **Pull request:** Gửi vào nhánh `dev` và tuân thủ [`.github/CONTRIBUTING.md`](.github/CONTRIBUTING.md) cùng [`AGENTS.md`](AGENTS.md).

<a id="giay-phep"></a>

## Giấy Phép

Bản quyền © 2026 **k4z3x0r** ([`k4z3x0r/kazexor-patches`](https://github.com/k4z3x0r/kazexor-patches)). Phát hành theo giấy phép **GNU General Public License v3.0** ([`LICENSE`](LICENSE)) kèm các điều khoản ghi nhận nguồn và bảo hộ thương hiệu bổ sung theo **GPL-3.0 §7(b) & §7(c)** tại [`NOTICE`](NOTICE).

Nếu bạn sử dụng, fork, trích xuất mã nguồn hoặc phân phối lại bất kỳ phần nào của kho lưu trữ này, bạn **bắt buộc phải**:

1. **Ghi nhận nguồn rõ ràng:** Ghi công dễ thấy và gắn liên kết ngược về **`KazeXor Patches` (`https://github.com/k4z3x0r/kazexor-patches`)** trong `README`, `NOTICE`, trang phân phối/phát hành và mục Giới thiệu/Pháp lý trong ứng dụng (`GPL-3.0 §5(d), §7(b)`).
2. **Giữ nguyên mọi thông báo pháp lý & tiêu đề tệp:** Bảo toàn nguyên vẹn [`LICENSE`](LICENSE), [`NOTICE`](NOTICE), [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) và toàn bộ tiêu đề `Copyright` / `SPDX` ở từng tệp mã nguồn (`GPL-3.0 §4, §7(b)`).
3. **Công khai chỉnh sửa & duy trì GPL-3.0:** Đánh dấu rõ các tệp đã chỉnh sửa (`GPL-3.0 §5(a)`) và công bố đầy đủ mã nguồn tương ứng theo **GNU GPL-3.0** (`GPL-3.0 §5(c), §6`).
4. **Tôn trọng thương hiệu dự án:** Không sử dụng `KazeXor`, `KazeXor Patches`, `Aurora X0R` hay `Morphe` làm tên hoặc thương hiệu cho các bản fork hay sản phẩm phái sinh (`GPL-3.0 §7(c)`).

Việc không tuân thủ các điều khoản trên sẽ tự động chấm dứt quyền sử dụng giấy phép theo **GPL-3.0 §8**.

Thông báo bản quyền, giấy phép thành phần bên thứ ba và hồ sơ tuân thủ nguồn mở được lưu trữ theo quy định tại [`NOTICE`](NOTICE) và [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

---

<a id="english"></a>

# KazeXor Patches (English)

> **Language / Ngôn ngữ:** 🇻🇳 [**Tiếng Việt**](#kazexor-patches) · 🇬🇧 **English**

Non-root Android patch bundle compatible with [Morphe](https://morphe.software), focused on **4 Android applications** (**Zalo**, **Locket Widget**, **Netflix**, and **Google Photos** — `378` clean-room, zero-bloat patches).

[Add to Morphe](https://morphe.software/add-source?github=k4z3x0r/kazexor-patches) · [Patch Guide](docs/PATCHES.md) · [Full Patch Catalog](PATCHES.md) · [Installation](#installation) · [License](#license)

## Overview

**KazeXor Patches** is a focused GPL-3.0 non-root Android patch suite built on our clean-room extension platform (`shared-ui/` and dedicated per-app declarative policy kernels). The bundle concentrates engineering depth on **4 flagship applications** (**Zalo**, **Locket Widget**, **Netflix**, and **Google Photos** — `378` lean, zero-bloat patches):

- **Shared KazeXor Platform (`shared-ui/` & `patches/.../shared/`):** Adaptive **Aurora X0R v4.0** UI & Theme Studio, offline **222-language (248-locale / 17-RTL)** Patch Settings localization engine, linear `O(N)` PII-redacting Smart Support & Diagnostics Center, lock-free reflection cache (`AuroraReflectCache`), predictive-back navigation guard (`AuroraBackGuard`), ELF64 executable-segment scanner (`AArch64ElfScanner`), and D8 `RETURN_VOID` register safety guards (`ReturnVoidSafety` / `ReturnHookSafety`).
- **4 Deep KazeXor Application Suites:** Each app runs on its own clean-room extension stack and declarative policy kernel (Zalo: on-device SSRF-safe phishing guard/OCR/VietQR/OLED dimmer, `PrismOpticsRenderer` AGSL & pure-Java call audio capture; Locket: 22 creative studios including Camera Studio Pro 3D LUT `.cube`, Photobooth, Dual-Cam PiP, AVC transcoding, offline Wrapped & single-pass HBC v96 engine; Netflix: Widevine-L1-safe MX swipe gestures, A-B loop, WCAG subtitle backdrop, Cinema Audio DSP, `NetflixPolicyBinder` & 120Hz/60Hz thermal refresh governor; Google Photos: wait-free `PhotosDeviceProfileEngine` `Auto 4K XL` with hardware codec isolation, finite-state `PhotosTimelineSqlRewriter`, lossless ITU-T T.81 JPEG EXIF/GPS scrubber & PBKDF2-100k App Lock).
- **Morphe Ecosystem Compatibility:** Built with the [Morphe](https://morphe.software) toolchain with non-root [MicroG-RE](https://github.com/MorpheApp/MicroG-RE) integration.

Browse complete per-patch entries in [`PATCHES.md`](PATCHES.md) or the categorized application guide in [`docs/PATCHES.md`](docs/PATCHES.md).

## What Makes KazeXor Different

1. **Unified Shared Platform (`shared-ui/`, ~20.5k LOC Java):** All 4 apps share the independently built **Aurora X0R v4.0** settings engine: quarter-resolution (`0.25x`) AGSL `RuntimeShader` chrome with zero-allocation fallback on Android 8–12 (`AuroraGraphics.java`), thermal/frame-budget throttling (`AuroraPerformanceGovernor.java`), `X0R1` CRC32 theme share codes, an offline **222-language (+26 regional variants = 248 locales, 17 RTL)** Patch Settings localization engine (`AuroraGlobalStrings.java`, `AuroraLocaleSearchEngine.java`), lock-free `AuroraReflectCache`, unified `AuroraBackGuard`, and an in-app **Smart Support & Diagnostics Center** with linear `O(N)` PII/token scrubbing (`AuroraRedactor.java`).
2. **Clean-Room Declarative Policy Kernels:** Instead of brittle patches tied to obfuscated class names, all 4 apps run on dedicated declarative kernels (`ZaloPolicyKernel`, `LocketPolicyKernel` + `Wave9HermesRewriter`, `NetflixPolicyBinder`, `PhotosPatchKernel` + `PhotosDeviceProfileEngine`) paired with instant live in-app toggles.
3. **Zero-R8 Structural Hardening & Bytecode Safety:** `ReturnVoidSafety.kt` and `ReturnHookSafety.kt` prevent D8 register-clobber `VerifyError`s before `RETURN_VOID` hooks; `AArch64ElfScanner.kt` restricts native scanning strictly to `PT_LOAD` (`PF_X`) executable segments; `ExtensionBridgeVerificationTest` validates every Kotlin-to-`.mpe` DEX bridge call; and `AnimalSniffer` enforces Android API 26 compatibility across the compiled `.mpp` bundle.
4. **Strict Non-Root & Safety Boundaries:** No root (`su`, Magisk, KernelSU, LSPosed/Xposed), no invasive permissions (`SYSTEM_ALERT_WINDOW`, `WRITE_SETTINGS`, `QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`), and no Widevine DRM or Play Billing bypasses.

## Architecture & Core Capabilities

| Application | Flagship Capabilities | KazeXor Engineering |
| :--- | :--- | :--- |
| **All 4 Apps (`shared-ui`)** | Aurora X0R v4.0 Hub, 222-language (248-locale / 17-RTL) offline UI, `X0R1` Theme Studio, `AuroraRedactor` diagnostics | Independently built cross-app UI, `0.25x` AGSL renderer, thermal governor, offline locale search, `AuroraReflectCache`, `AuroraBackGuard`, `AArch64ElfScanner`, and `ReturnVoidSafety` / `ReturnHookSafety` register guards. |
| **Zalo** | `HEAD`-only SSRF-safe Phishing/Punycode guard, offline bank/tracking entity extractor, on-device OCR + VietQR decoder, zero-overlay OLED Night Dimmer, PrismGlass AGSL navigation chrome, pure-Java call capture | Clean-room architecture on `ZaloPolicyKernel` & `ZaloAckPacketPolicy`: `PrismOpticsRenderer` AGSL chrome, pure-Java `JavaAudioCaptureSession` (`#6`), Mini Chat bitmask-delta touch fix (`#22`/`#30`), 4-surface `WallCommentPhotoPicker` (`#20`), clean-room MicroG Drive/Maps bridges, and foreground OAuth recovery (`#27`). |
| **Locket Widget** | 22 creative studios: Camera Studio Pro (15 GPU filters, 3D LUT `.cube`, Burst Photobooth, RGB Ring Light, Dual-Cam PiP, 35mm Half-Frame, CineStill 800T), HEVC→AVC upload transcoding, offline Wrapped & Heatmap, 9:16 Story Card Studio | Clean-room architecture on `LocketPolicyKernel` & `Wave9HermesRewriter`: single-pass offset-free HBC v96 engine, unified `LocketMediaListenerService`, WCAG-contrast `LocketAccentColorEngine`, TTL-cached `LocketUsernameLookup`, and 35+ JUnit suites. |
| **Netflix** | Widevine-L1-safe MX-Player swipe gestures, A-B loop, WCAG custom subtitle backdrop, Cinema Audio DSP, Smart 120Hz Browse / 60Hz Playback thermal governor, per-app SOCKS5/HTTP proxy, clean-room W^X `libkxguard.so` | Clean-room architecture on `NetflixPolicyBinder`, KazeXor's clean-room 16 KB BTI/PAC AArch64 `libkxguard.so` (`native/kxguard/`), structured 263-genre JSON catalog (`kazexor_genre_catalog.json`), cached-reflection `NetflixAutoSkipper`, and unified `NetflixRotationLock` state machine. |
| **Google Photos** | Wait-free `PhotosDeviceProfileEngine` (`Auto 4K XL` + `Media3`/`ExoPlayer`/`CameraX`/`WorkManager` isolation), 10 GiB 4K cap, lossless ITU-T T.81 JPEG EXIF/GPS scrubber, 120Hz with thermal guard, PBKDF2-100k App Lock | Lean 34-patch zero-bloat suite on `PhotosPatchKernel`: automatic 2016–2099 generation-flag isolation across `Build` & all 3 `PackageManager` APIs, finite-state SQLite lexical tokenizer `PhotosTimelineSqlRewriter`, and MicroG-RE compatibility. |

## Supported Applications

The table below reflects the **4 applications** currently distributed in `patches-list.json` and is automatically synced on release. Browse full patch descriptions and options in [`PATCHES.md`](PATCHES.md) or the categorized guide in [`docs/PATCHES.md`](docs/PATCHES.md).

<!-- PATCHES_START -->
> **[v1.0.0-dev.1](https://github.com/huycza01-a11y/finmod/releases/tag/v1.0.0-dev.1)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`dev`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**378 patches** across **4 apps**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | <img src="https://publicmetadata.co.uk/com.google.android.apps.photos" width="24" height="24" align="absmiddle" alt=""> [**Google Photos**](PATCHES.md#google-photos-comgoogleandroidappsphotos) | 34 | `8.3.0.1035852144` | [`com.google.android.apps.photos`](https://play.google.com/store/apps/details?id=com.google.android.apps.photos) |
| 2 | <img src="https://publicmetadata.co.uk/com.locket.Locket" width="24" height="24" align="absmiddle" alt=""> [**Locket Widget**](PATCHES.md#locket-widget-comlocketlocket) | 132 | `1.247.3` | [`com.locket.Locket`](https://play.google.com/store/apps/details?id=com.locket.Locket) |
| 3 | <img src="https://publicmetadata.co.uk/com.netflix.mediaclient" width="24" height="24" align="absmiddle" alt=""> [**Netflix**](PATCHES.md#netflix-comnetflixmediaclient) | 71 | `9.95.0 build 3 74836` | [`com.netflix.mediaclient`](https://play.google.com/store/apps/details?id=com.netflix.mediaclient) |
| 4 | <img src="https://publicmetadata.co.uk/com.zing.zalo" width="24" height="24" align="absmiddle" alt=""> [**Zalo**](PATCHES.md#zalo-comzingzalo) | 141 | `26.12.01` | [`com.zing.zalo`](https://play.google.com/store/apps/details?id=com.zing.zalo) |
<!-- PATCHES_END -->

## Installation

1. Open **Morphe Manager → Sources → `+`** and add `https://github.com/k4z3x0r/kazexor-patches` (or tap [Add to Morphe](https://morphe.software/add-source?github=k4z3x0r/kazexor-patches)).
2. Obtain an unmodified stock APK matching the declared version in [Supported Applications](#supported-applications) (e.g., from Google Play or APKMirror).
3. Select the app in Morphe Manager, choose your desired patches, tap **Patch**, and install the output APK (no root required). Optional features can be toggled live inside the in-app **Aurora X0R** settings screen.
4. *(Optional)* Verify release bundle provenance with GitHub CLI:
   ```bash
   gh attestation verify patches-<version>.mpp --repo k4z3x0r/kazexor-patches
   ```

## Release Channels

- **`main` (Stable):** Production `.mpp` releases published from reviewed `dev -> main` pull requests.
- **`dev` (Development / Pre-Release):** Active integration branch where all new changes, documentation updates, bug fixes, and pre-release (`v*-dev.N`) builds land first. Unreleased commits on `dev` are **not** included in the latest stable `.mpp` bundle until the `dev -> main` pull request is merged.

## Development Workflow

All development changes target the **`dev`** branch (or short-lived `feature/*`, `fix/*`, `docs/*` branches merged into `dev`). Direct development commits and force pushes to `main` are prohibited. Pushing changes to `dev` automatically opens or updates a `dev -> main` pull request via `.github/workflows/open_pull_request.yml`. Stable releases are promoted by merging that pull request into `main`, preferentially after a 24–48 hour validation window on `dev` (shorter only for justified urgent bug fixes).

## Testing and Compatibility

Every change is validated through Gradle compilation, JUnit/Robolectric unit tests (`./gradlew test :patches:buildAndroid :patches:checkAndroidApi :patches:generatePatchesList`), `ExtensionBridgeVerificationTest`, `AnimalSniffer` Android API 26 verification, and automated CI static/security/localization/bytecode gates. When official stock APKs are available locally, patches are additionally validated with Morphe CLI `--validate`, `dexdump -c`, `apksigner`, and physical ARM64 Android 15 ART testing (`scripts/art_verify_gate.py`).

**Limitations:** Not every app/version/Android-API combination can be hardware-tested on every commit; compatibility tables report declared targets, and unversioned experimental fallbacks may break when upstream apps change obfuscation or server checks. Server-side integrity checks (such as Google OAuth SHA-1 checks) are preserved rather than bypassed.

## Contributions and Feedback

- **Bug reports & feature requests:** Use the repository [Issue templates](https://github.com/k4z3x0r/kazexor-patches/issues/new/choose) or export a redacted diagnostic bundle from the in-app **Aurora X0R → Support Center**.
- **Security issues:** Report privately via [GitHub Security Advisories](https://github.com/k4z3x0r/kazexor-patches/security/advisories/new) (see [`.github/SECURITY.md`](.github/SECURITY.md)).
- **Pull requests:** Target `dev` and follow [`.github/CONTRIBUTING.md`](.github/CONTRIBUTING.md) and [`AGENTS.md`](AGENTS.md).

## License

Copyright © 2026 **k4z3x0r** ([`k4z3x0r/kazexor-patches`](https://github.com/k4z3x0r/kazexor-patches)). Licensed under the **GNU General Public License v3.0** ([`LICENSE`](LICENSE)) with additional **GPL-3.0 §7(b) & §7(c)** attribution and branding terms in [`NOTICE`](NOTICE).

If you use, fork, extract code from, or redistribute any part of this repository, you **must**:

1. **Credit the source:** Visibly attribute and link back to **`KazeXor Patches` (`https://github.com/k4z3x0r/kazexor-patches`)** in your `README`, `NOTICE`, distribution/release page, and in-app About/Legal notices (`GPL-3.0 §5(d), §7(b)`).
2. **Preserve all legal notices & headers:** Keep [`LICENSE`](LICENSE), [`NOTICE`](NOTICE), [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md), and every file-level `Copyright` / `SPDX` header intact (`GPL-3.0 §4, §7(b)`).
3. **Disclose modifications & keep it GPL-3.0:** Clearly mark modified files (`GPL-3.0 §5(a)`) and publish the complete corresponding source code under **GNU GPL-3.0** (`GPL-3.0 §5(c), §6`).
4. **Respect project branding:** Do not use `KazeXor`, `KazeXor Patches`, `Aurora X0R`, or `Morphe` as the name/branding of forks or derivative works (`GPL-3.0 §7(c)`).

Failure to comply with these terms automatically terminates license rights under **GPL-3.0 §8**.

Copyright notices, third-party component licenses, and open-source legal records are maintained in [`NOTICE`](NOTICE) and [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
