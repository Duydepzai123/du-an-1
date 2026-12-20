# AutoBuild Rust + Fabric Mod (Minecraft 26.3)

Bộ mã nguồn hoàn chỉnh được dựng từ tệp `Huong_Dan_Mod_AutoBuild_Rust_Litematica_26_3.docx`, đã **rà soát, nâng cấp tối ưu và sửa các lỗi kỹ thuật** để chạy chuẩn trên Minecraft 26.3.

## Các lỗi đã phát hiện và sửa so với hướng dẫn gốc

1. **Sai phiên bản JDK (quan trọng)**: Hướng dẫn cũ ghi JDK 21, nhưng Minecraft 26.3 + Fabric Loom 1.18.3 yêu cầu **Java 25** (`options.release = 25`, `fabric.mod.json` `"java": ">=25"`).
2. **Sai mapping và cấu hình Gradle 26.3**: Hướng dẫn cũ dùng Yarn mapping (`MinecraftClient`, `client.world`, `interactionManager`). Minecraft 26.3 không còn obfuscated nên dùng tên gốc Mojang (`Minecraft`, `client.level`, `client.gameMode`), plugin `net.fabricmc.fabric-loom`, không khai báo dòng `mappings`, và dùng `implementation`/`compileOnly` thay cho `modImplementation`/`modCompileOnly`.
3. **Lỗi chia chunk với tọa độ âm**: Nếu dùng phép chia `/` (`-1 / 16 == 0`), block ở `x = -1` sẽ bị xếp nhầm vào chunk `0`. Đã sửa bằng `div_euclid(16)` (`-1 -> chunk -1`).
4. **Hiệu năng O(N) & JNI overhead**: Đã thay `VecDeque` phẳng bằng `HashMap<(i32, i32), Vec<TargetBlock>>` chia theo chunk 16×16 để chỉ quét các chunk lân cận trong tầm `reach`, kèm `addTargetBlocksBatch(int[])` để nạp hàng loạt 1 lần qua JNI.
5. **Chống trùng lặp & ưu tiên Y thấp nhất toàn vùng**: Thêm `HashSet<(i32, i32, i32)>` loại block trùng và sắp xếp ứng viên theo `(y, dist_sq)` trên toàn vùng chunk quanh người chơi để tránh chunk A đặt tầng cao trước khi chunk B đặt tầng thấp.
6. **Chống crash JVM từ Rust panic**: Bỏ `.expect(...)` trong các hàm JNI (kết hợp `panic = "abort"` trong `Cargo.toml` sẽ làm văng game ngay lập tức), thay bằng xử lý lỗi an toàn trả về mảng rỗng; tự phục hồi `Mutex` nếu bị poisoned (`unwrap_or_else(|e| e.into_inner())`).
7. **Nạp thư viện native an toàn**: Thêm `NativeLoader.java` tự trích xuất `.dll`/`.so`/`.dylib` từ `src/main/resources/natives/` ra thư mục tạm, kèm fallback về `natives/` hoặc `java.library.path`.
8. **Rò rỉ hàng đợi khi đổi server**: Đã bổ sung `ClientPlayConnectionEvents.DISCONNECT` trong `AutoBuildClient.java` để tự tắt `enabled` và gọi `RustBridge.clearQueue()`.

## Phiên bản đã xác minh cho Minecraft 26.3

| Thành phần | Phiên bản |
| :--- | :--- |
| Java (JDK) | `25` |
| Minecraft | `26.3` |
| Fabric Loader | `0.19.5` |
| Fabric Loom | `1.18.3` |
| Fabric API | `0.161.0+26.3` |
| MaLiLib | `0.30.2` |
| Litematica | `0.29.2` |

## Cách build & chạy trên Windows 11

1. Cài **Rust** (`rustup`), **JDK 25** (Adoptium Temurin 25 hoặc Oracle JDK 25), và **IntelliJ IDEA** (hoặc Gradle).
2. Chạy `build_windows.bat` để:
   - Build `rust_core/target/release/litematica_autobuild_core.dll`
   - Tự copy vào `fabric_mod/src/main/resources/natives/`
   - Chạy build mod nếu đã có `gradlew.bat`
3. Lần đầu mở `fabric_mod` bằng IntelliJ IDEA để tạo `gradlew.bat`, hoặc chạy `gradle wrapper` trong thư mục `fabric_mod`, sau đó chạy `./gradlew.bat build` (hoặc `./gradlew.bat runClient` để test trực tiếp).
4. Kiểm thử lõi Rust:
   ```bash
   cd rust_core
   cargo test
   ```
5. Khi tích hợp trực tiếp API của Litematica, bỏ file `.jar` của `malilib 0.30.2` và `litematica 0.29.2` vào `fabric_mod/libs/`, mở comment `compileOnly fileTree(...)` trong `build.gradle`, và nối hàm `placeBlockAt(...)` trong `AutoBuildClient.java` với logic xoay hướng nhìn / đặt block.

## Lưu ý khi chơi trên server Paper / có Anti-Cheat

- Giữ `maxPerTick = 1` hoặc `2` và `tickInterval = 2` (hoặc `3`) để tránh kick do `packet-limiter`.
- Trên server có **GrimAC**, không gửi gói đặt block hàng loạt không có xoay hướng nhìn (rotation) và raycast hợp lệ.
