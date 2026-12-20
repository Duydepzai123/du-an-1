use jni::objects::{JClass, JIntArray};
use jni::sys::{jdouble, jint, jintArray};
use jni::JNIEnv;
use std::collections::{HashMap, HashSet};
use std::sync::{Mutex, MutexGuard, OnceLock};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct TargetBlock {
    pub x: i32,
    pub y: i32,
    pub z: i32,
    pub block_id: i32,
}

#[inline]
fn chunk_coord(v: i32) -> (i32, i32) {
    // Dùng div_euclid thay vì phép chia `/` để tọa độ âm (vd: -1) thuộc chunk -1 thay vì chunk 0
    (v.div_euclid(16), v)
}

#[inline]
fn chunk_key(x: i32, z: i32) -> (i32, i32) {
    (chunk_coord(x).0, chunk_coord(z).0)
}

pub struct BuildState {
    /// Chia block theo chunk (cx, cz) để chỉ quét 3x3 chunk xung quanh người chơi — gần O(1)
    chunks: HashMap<(i32, i32), Vec<TargetBlock>>,
    /// Tập tọa độ đã có trong hàng đợi để tránh thêm trùng lặp
    coords: HashSet<(i32, i32, i32)>,
    tick_counter: i32,
    total_blocks: usize,
}

impl BuildState {
    pub fn new() -> Self {
        Self {
            chunks: HashMap::new(),
            coords: HashSet::new(),
            tick_counter: 0,
            total_blocks: 0,
        }
    }

    pub fn clear(&mut self) {
        self.chunks.clear();
        self.coords.clear();
        self.tick_counter = 0;
        self.total_blocks = 0;
    }

    pub fn add_block(&mut self, x: i32, y: i32, z: i32, block_id: i32) -> bool {
        if !self.coords.insert((x, y, z)) {
            return false;
        }
        let key = chunk_key(x, z);
        self.chunks
            .entry(key)
            .or_default()
            .push(TargetBlock { x, y, z, block_id });
        self.total_blocks += 1;
        true
    }

    pub fn sort_all_bottom_up(&mut self) {
        for bucket in self.chunks.values_mut() {
            bucket.sort_unstable_by_key(|b| (b.y, b.x, b.z));
        }
    }

    pub fn remove_block(&mut self, x: i32, y: i32, z: i32) -> bool {
        if !self.coords.remove(&(x, y, z)) {
            return false;
        }
        let key = chunk_key(x, z);
        if let Some(bucket) = self.chunks.get_mut(&key) {
            if let Some(pos) = bucket.iter().position(|b| b.x == x && b.y == y && b.z == z) {
                bucket.remove(pos);
                self.total_blocks = self.total_blocks.saturating_sub(1);
                if bucket.is_empty() {
                    self.chunks.remove(&key);
                }
                return true;
            }
        }
        false
    }

    /// Lấy tối đa `max_per_tick` block trong tầm `reach`, ưu tiên Y thấp nhất trước
    /// trên TOÀN BỘ vùng chunk lân cận (tránh chunk A đặt tầng cao trước khi chunk B đặt tầng thấp).
    pub fn next_blocks_to_place(
        &mut self,
        player_x: f64,
        player_y: f64,
        player_z: f64,
        reach: f64,
        max_per_tick: i32,
        tick_interval: i32,
    ) -> Vec<i32> {
        let interval = tick_interval.max(1);
        let limit = max_per_tick.max(1) as usize;
        if reach <= 0.0 {
            return Vec::new();
        }

        self.tick_counter += 1;
        if self.tick_counter < interval {
            return Vec::new();
        }
        self.tick_counter = 0;

        let reach_sq = reach * reach;
        let center_cx = player_x.floor() as i32;
        let center_cz = player_z.floor() as i32;
        let min_cx = (center_cx - reach.ceil() as i32).div_euclid(16);
        let max_cx = (center_cx + reach.ceil() as i32).div_euclid(16);
        let min_cz = (center_cz - reach.ceil() as i32).div_euclid(16);
        let max_cz = (center_cz + reach.ceil() as i32).div_euclid(16);

        // Thu thập ứng viên trong tầm reach từ các chunk phủ bởi bán kính reach
        // Tuple: (y, dist_sq_bits_key, chunk_key, index_in_bucket)
        let mut candidates: Vec<(i32, u64, (i32, i32), usize)> = Vec::new();

        for cx in min_cx..=max_cx {
            for cz in min_cz..=max_cz {
                let key = (cx, cz);
                if let Some(bucket) = self.chunks.get(&key) {
                    for (idx, block) in bucket.iter().enumerate() {
                        let dx = (block.x as f64 + 0.5) - player_x;
                        let dy = (block.y as f64 + 0.5) - player_y;
                        let dz = (block.z as f64 + 0.5) - player_z;
                        let dist_sq = dx * dx + dy * dy + dz * dz;
                        if dist_sq <= reach_sq {
                            // dist_sq >= 0.0 nên to_bits() giữ nguyên thứ tự tăng dần
                            candidates.push((block.y, dist_sq.to_bits(), key, idx));
                        }
                    }
                }
            }
        }

        if candidates.is_empty() {
            return Vec::new();
        }

        // Sắp xếp toàn cục trong vùng lân cận: ưu tiên Y thấp nhất, sau đó gần người chơi nhất
        candidates.sort_unstable_by_key(|c| (c.0, c.1));
        candidates.truncate(limit);

        // Ghi nhận kết quả và gom các index cần xóa theo từng chunk (xóa từ lớn -> bé để không lệch index)
        let mut result = Vec::with_capacity(candidates.len() * 4);
        let mut removals: HashMap<(i32, i32), Vec<usize>> = HashMap::new();

        for (_, _, key, idx) in candidates {
            if let Some(bucket) = self.chunks.get(&key) {
                let b = bucket[idx];
                result.push(b.x);
                result.push(b.y);
                result.push(b.z);
                result.push(b.block_id);
                self.coords.remove(&(b.x, b.y, b.z));
                removals.entry(key).or_default().push(idx);
            }
        }

        for (key, mut indices) in removals {
            indices.sort_unstable_by(|a, b| b.cmp(a));
            if let Some(bucket) = self.chunks.get_mut(&key) {
                for idx in indices {
                    bucket.swap_remove(idx);
                    self.total_blocks = self.total_blocks.saturating_sub(1);
                }
                if bucket.is_empty() {
                    self.chunks.remove(&key);
                } else {
                    // Duy trì thứ tự Y tăng dần cho chunk sau swap_remove
                    bucket.sort_unstable_by_key(|b| (b.y, b.x, b.z));
                }
            }
        }

        result
    }
}

impl Default for BuildState {
    fn default() -> Self {
        Self::new()
    }
}

fn state() -> &'static Mutex<BuildState> {
    static STATE: OnceLock<Mutex<BuildState>> = OnceLock::new();
    STATE.get_or_init(|| Mutex::new(BuildState::new()))
}

fn lock_state() -> MutexGuard<'static, BuildState> {
    // Tự phục hồi nếu Mutex bị poisoned thay vì bỏ qua âm thầm
    state().lock().unwrap_or_else(|e| e.into_inner())
}

fn vec_to_jint_array(env: &JNIEnv, data: &[i32]) -> jintArray {
    let arr: JIntArray = match env.new_int_array(data.len() as i32) {
        Ok(a) => a,
        Err(_) => return std::ptr::null_mut(),
    };
    if !data.is_empty() && env.set_int_array_region(&arr, 0, data).is_err() {
        return std::ptr::null_mut();
    }
    arr.into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_clearQueue(
    _env: JNIEnv,
    _class: JClass,
) {
    lock_state().clear();
}

#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_addTargetBlock(
    _env: JNIEnv,
    _class: JClass,
    x: jint,
    y: jint,
    z: jint,
    block_id: jint,
) {
    lock_state().add_block(x, y, z, block_id);
}

/// Nhận batch mảng [x, y, z, blockId, ...] một lần duy nhất từ Java để giảm JNI overhead
#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_addTargetBlocksBatch(
    env: JNIEnv,
    _class: JClass,
    packed: JIntArray,
) -> jint {
    let len = match env.get_array_length(&packed) {
        Ok(l) if l >= 4 => l as usize,
        _ => return 0,
    };
    let usable_len = len - (len % 4);
    let mut buf = vec![0i32; usable_len];
    if env.get_int_array_region(&packed, 0, &mut buf).is_err() {
        return 0;
    }

    let mut s = lock_state();
    let mut added = 0i32;
    for chunk in buf.chunks_exact(4) {
        if s.add_block(chunk[0], chunk[1], chunk[2], chunk[3]) {
            added += 1;
        }
    }
    added
}

#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_removeTargetBlock(
    _env: JNIEnv,
    _class: JClass,
    x: jint,
    y: jint,
    z: jint,
) {
    lock_state().remove_block(x, y, z);
}

#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_sortQueueBottomUp(
    _env: JNIEnv,
    _class: JClass,
) {
    lock_state().sort_all_bottom_up();
}

#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_getQueueSize(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    lock_state().total_blocks.min(i32::MAX as usize) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_example_autobuild_RustBridge_getNextBlocksToPlace(
    env: JNIEnv,
    _class: JClass,
    player_x: jdouble,
    player_y: jdouble,
    player_z: jdouble,
    reach: jdouble,
    max_per_tick: jint,
    tick_interval: jint,
) -> jintArray {
    let result = lock_state().next_blocks_to_place(
        player_x,
        player_y,
        player_z,
        reach,
        max_per_tick,
        tick_interval,
    );
    vec_to_jint_array(&env, &result)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_negative_chunk_coords() {
        assert_eq!(chunk_key(-1, -1), (-1, -1));
        assert_eq!(chunk_key(-16, -16), (-1, -1));
        assert_eq!(chunk_key(-17, 0), (-2, 0));
    }

    #[test]
    fn test_dedup_and_bottom_up_cross_chunk() {
        let mut s = BuildState::new();
        // Chunk (-1, 0) có block Y=65, Chunk (0, 0) có block Y=64
        assert!(s.add_block(-1, 65, 0, 1));
        assert!(!s.add_block(-1, 65, 0, 2)); // trùng tọa độ -> bị bỏ qua
        assert!(s.add_block(1, 64, 0, 3));
        s.sort_all_bottom_up();

        // Tick 1 (interval=2) -> rỗng
        assert!(s.next_blocks_to_place(0.0, 64.0, 0.0, 4.5, 2, 2).is_empty());
        // Tick 2 -> ưu tiên Y=64 trước Y=65 dù khác chunk
        let batch = s.next_blocks_to_place(0.0, 64.0, 0.0, 4.5, 2, 2);
        assert_eq!(batch, vec![1, 64, 0, 3, -1, 65, 0, 1]);
        assert_eq!(s.total_blocks, 0);
    }

    #[test]
    fn test_reach_filter() {
        let mut s = BuildState::new();
        s.add_block(100, 64, 100, 1);
        s.add_block(2, 64, 0, 2);
        let batch = s.next_blocks_to_place(0.0, 64.0, 0.0, 4.5, 4, 1);
        assert_eq!(batch, vec![2, 64, 0, 2]);
        assert_eq!(s.total_blocks, 1);
    }
}
