package com.example.autobuild;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tự động nạp thư viện Rust native (.dll / .so / .dylib) từ trong file .jar
 * ra thư mục tạm, kèm fallback về java.library.path để tránh lỗi UnsatisfiedLinkError.
 */
public final class NativeLoader {
    private static final Logger LOGGER = LoggerFactory.getLogger("autobuild-rust");
    private static final String LIB_BASE_NAME = "litematica_autobuild_core";

    private NativeLoader() {}

    public static boolean loadNativeLibrary() {
        String libFileName = detectLibraryFileName();
        String resourcePath = "/natives/" + libFileName;

        // 1. Ưu tiên trích xuất từ resource trong file .jar
        try (InputStream in = NativeLoader.class.getResourceAsStream(resourcePath)) {
            if (in != null) {
                Path tempDir = Files.createTempDirectory("autobuild_rust_");
                tempDir.toFile().deleteOnExit();
                Path extracted = tempDir.resolve(libFileName);
                extracted.toFile().deleteOnExit();

                Files.copy(in, extracted, StandardCopyOption.REPLACE_EXISTING);
                System.load(extracted.toAbsolutePath().toString());
                LOGGER.info("Đã nạp thư viện native từ JAR: {}", extracted);
                return true;
            }
        } catch (IOException | UnsatisfiedLinkError e) {
            LOGGER.warn("Không thể nạp {} từ resource nội bộ: {}", resourcePath, e.getMessage());
        }

        // 2. Fallback: tìm trong java.library.path hoặc run/natives/
        Path localNative = Path.of("natives", libFileName).toAbsolutePath();
        if (Files.exists(localNative)) {
            try {
                System.load(localNative.toString());
                LOGGER.info("Đã nạp thư viện native từ thư mục chạy: {}", localNative);
                return true;
            } catch (UnsatisfiedLinkError e) {
                LOGGER.error("Lỗi khi nạp {}: {}", localNative, e.getMessage());
            }
        }

        try {
            System.loadLibrary(LIB_BASE_NAME);
            LOGGER.info("Đã nạp thư viện native từ java.library.path: {}", LIB_BASE_NAME);
            return true;
        } catch (UnsatisfiedLinkError e) {
            LOGGER.error(
                "Không tìm thấy {}! Hãy build Rust core (cargo build --release) và đặt vào src/main/resources/natives/ hoặc run/natives/. Chi tiết: {}",
                libFileName,
                e.getMessage()
            );
            return false;
        }
    }

    public static String detectLibraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return LIB_BASE_NAME + ".dll";
        }
        if (os.contains("mac")) {
            return "lib" + LIB_BASE_NAME + ".dylib";
        }
        return "lib" + LIB_BASE_NAME + ".so";
    }
}
