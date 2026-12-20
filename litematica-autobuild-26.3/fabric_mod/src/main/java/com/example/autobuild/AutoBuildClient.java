package com.example.autobuild;

import com.example.autobuild.command.AutoBuildCommands;
import com.example.autobuild.process.AutoBuildProcess;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entrypoint chính cho AutoBuild VN v0.4.0 (Fabric 26.3, Java 25, không cần Meteor Client).
 * Tách mô-đun theo cấu trúc gọn của Baritone: schematic/ + process/ + command/ + RustBridge.
 */
public class AutoBuildClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("autobuild-vn");

    public static final AutoBuildProcess PROCESS = new AutoBuildProcess();

    @Override
    public void onInitializeClient() {
        if (!RustBridge.isLoaded()) {
            LOGGER.warn("AutoBuild VN chưa sẵn sàng vì thiếu file native ({}).",
                NativeLoader.detectLibraryFileName());
        } else {
            LOGGER.info("AutoBuild VN v0.4.0 (Rust Core 26.3) đã khởi tạo thành công!");
        }

        ClientCommandRegistrationCallback.EVENT.register(AutoBuildCommands::register);

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PROCESS.reset());

        ClientTickEvents.END_CLIENT_TICK.register(PROCESS::onTick);
    }
}
