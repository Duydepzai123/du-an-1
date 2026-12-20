#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"

echo "=== [1/3] Build lõi Rust (.so) ==="
cd "$ROOT/rust_core"
cargo build --release

echo "=== [2/3] Copy liblitematica_autobuild_core.so vào resources/natives/ ==="
mkdir -p "$ROOT/fabric_mod/src/main/resources/natives"
cp "$ROOT/rust_core/target/release/liblitematica_autobuild_core.so" \
   "$ROOT/fabric_mod/src/main/resources/natives/liblitematica_autobuild_core.so"

echo "=== [3/3] Build Fabric Mod (.jar) ==="
cd "$ROOT/fabric_mod"
if [ -x "./gradlew" ]; then
    ./gradlew build
else
    echo "[LƯU Ý] Chưa có ./gradlew. Mở thư mục fabric_mod bằng IntelliJ IDEA (JDK 25) hoặc chạy: gradle wrapper && ./gradlew build"
fi
echo "=== HOÀN TẤT ==="
