use frameforge_core::color::{ColorEngine, ColorGradingParams};
use frameforge_core::graph::NodeGraph;
use frameforge_core::vector::VectorStroke;
use jni::objects::{JByteBuffer, JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jint, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicBool, Ordering};

static ENGINE_TAINTED: AtomicBool = AtomicBool::new(false);

fn run_guarded<F, T>(fallback: T, allow_when_tainted: bool, f: F) -> T
where
    F: FnOnce() -> T,
{
    if ENGINE_TAINTED.load(Ordering::Acquire) && !allow_when_tainted {
        return fallback;
    }
    match catch_unwind(AssertUnwindSafe(f)) {
        Ok(val) => val,
        Err(_) => {
            ENGINE_TAINTED.store(true, Ordering::Release);
            fallback
        }
    }
}

pub fn probe_capabilities_inner(trigger_test_panic: bool) -> String {
    if trigger_test_panic {
        match catch_unwind(AssertUnwindSafe(|| -> String {
            panic!("frameforge controlled panic recovery self-test");
        })) {
            Ok(v) => v,
            Err(_) => {
                ENGINE_TAINTED.store(true, Ordering::Release);
                serde_json::json!({
                    "ok": false,
                    "tainted": true,
                    "arch": std::env::consts::ARCH,
                    "error": "caught native panic safely"
                })
                .to_string()
            }
        }
    } else {
        if ENGINE_TAINTED.load(Ordering::Acquire) {
            return serde_json::json!({
                "ok": false,
                "tainted": true,
                "arch": std::env::consts::ARCH,
                "error": "engine tainted from prior panic — reset required"
            })
            .to_string();
        }
        let threads = std::thread::available_parallelism()
            .map(|n| n.get())
            .unwrap_or(4);
        serde_json::json!({
            "ok": true,
            "tainted": false,
            "arch": std::env::consts::ARCH,
            "threads": threads,
            "version": env!("CARGO_PKG_VERSION")
        })
        .to_string()
    }
}

pub fn reset_tainted_latch() -> bool {
    ENGINE_TAINTED.store(false, Ordering::Release);
    true
}

/// Initializes the native FrameForge engine core
#[no_mangle]
pub extern "system" fn Java_com_example_frameforge_nativecore_NativeEngine_nativeInit(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    run_guarded(0, true, || {
        reset_tainted_latch();
        1
    })
}

/// Probes native Rust worker capabilities or tests panic-safe latch recovery.
#[no_mangle]
pub extern "system" fn Java_com_example_frameforge_nativecore_NativeEngine_nativeProbeCapabilities(
    env: JNIEnv,
    _class: JClass,
    trigger_test_panic: jboolean,
) -> jstring {
    let payload = probe_capabilities_inner(trigger_test_panic != 0);
    match env.new_string(payload) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Clears the tainted latch after an isolated native panic recovery test.
#[no_mangle]
pub extern "system" fn Java_com_example_frameforge_nativecore_NativeEngine_nativeResetPanicLatch(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    if reset_tainted_latch() {
        1
    } else {
        0
    }
}

/// Applies 144Hz Catmull-Rom spline smoothing to stylus input points
#[no_mangle]
pub extern "system" fn Java_com_example_frameforge_nativecore_NativeEngine_nativeSmoothStroke(
    env: JNIEnv,
    _class: JClass,
    x_array: JFloatArray,
    y_array: JFloatArray,
    pressure_array: JFloatArray,
    tilt_array: JFloatArray,
    subdivisions: jint,
) -> jstring {
    let result_json: Option<String> = run_guarded(None, false, || {
        let len = env.get_array_length(&x_array).ok()? as usize;
        let mut xs = vec![0.0f32; len];
        let mut ys = vec![0.0f32; len];
        let mut pressures = vec![0.0f32; len];
        let mut tilts = vec![0.0f32; len];

        let _ = env.get_float_array_region(&x_array, 0, &mut xs);
        let _ = env.get_float_array_region(&y_array, 0, &mut ys);
        let _ = env.get_float_array_region(&pressure_array, 0, &mut pressures);
        let _ = env.get_float_array_region(&tilt_array, 0, &mut tilts);

        let mut stroke = VectorStroke::new("stroke", 0xFF000000, 10.0, 1.0);
        for i in 0..len {
            stroke.add_point(xs[i], ys[i], pressures[i], tilts[i]);
        }

        let smoothed = stroke.generate_smooth_path(subdivisions.max(1) as usize);
        Some(serde_json::to_string(&smoothed).unwrap_or_default())
    });

    match result_json.and_then(|json| env.new_string(json).ok()) {
        Some(s) => s.into_raw(),
        None => std::ptr::null_mut(),
    }
}

/// Direct zero-copy color grading on an Android direct byte buffer
#[no_mangle]
pub extern "system" fn Java_com_example_frameforge_nativecore_NativeEngine_nativeApplyColorGrade(
    env: JNIEnv,
    _class: JClass,
    buffer: JByteBuffer,
    width: jint,
    height: jint,
    kelvin: jfloat,
    exposure: jfloat,
    contrast: jfloat,
    saturation: jfloat,
) -> jboolean {
    run_guarded(0, false, || {
        if width <= 0 || height <= 0 {
            return 0;
        }
        let raw_addr = match env.get_direct_buffer_address(&buffer) {
            Ok(addr) => addr,
            Err(_) => return 0,
        };
        let expected_len = match (width as usize).checked_mul(height as usize).and_then(|p| p.checked_mul(4)) {
            Some(l) => l,
            None => return 0,
        };
        let slice = unsafe { std::slice::from_raw_parts_mut(raw_addr, expected_len) };

        let mut params = ColorGradingParams::default();
        params.kelvin = kelvin;
        params.exposure = exposure;
        params.contrast = contrast;
        params.cdl.saturation = saturation;

        ColorEngine::process_rgba_buffer(slice, &params);
        1
    })
}

/// Auto-arranges a node graph DAG using topological layout in Rust
#[no_mangle]
pub extern "system" fn Java_com_example_frameforge_nativecore_NativeEngine_nativeAutoArrangeGraph(
    mut env: JNIEnv,
    _class: JClass,
    graph_json: JString,
    col_width: jfloat,
    row_height: jfloat,
    start_x: jfloat,
    start_y: jfloat,
) -> jstring {
    let input: String = match env.get_string(&graph_json) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };

    let result_json: Option<String> = run_guarded(None, false, || {
        let mut graph: NodeGraph = serde_json::from_str(&input).ok()?;
        graph.auto_arrange(col_width, row_height, start_x, start_y);
        Some(serde_json::to_string(&graph).unwrap_or_default())
    });

    match result_json.and_then(|output| env.new_string(output).ok()) {
        Some(s) => s.into_raw(),
        None => std::ptr::null_mut(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Mutex;

    static TEST_LOCK: Mutex<()> = Mutex::new(());

    #[test]
    fn test_probe_reports_ok_when_untainted() {
        let _guard = TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        assert!(reset_tainted_latch());
        let raw = probe_capabilities_inner(false);
        let parsed: serde_json::Value = serde_json::from_str(&raw).expect("valid json");
        assert_eq!(parsed["ok"], serde_json::json!(true));
        assert_eq!(parsed["tainted"], serde_json::json!(false));
        assert!(parsed["threads"].as_u64().unwrap_or(0) >= 1);
    }

    #[test]
    fn test_controlled_panic_trips_tainted_latch_and_resets() {
        let _guard = TEST_LOCK.lock().unwrap_or_else(|e| e.into_inner());
        assert!(reset_tainted_latch());

        // Trigger a controlled panic: must catch cleanly instead of aborting process
        let panic_res = probe_capabilities_inner(true);
        let panic_json: serde_json::Value = serde_json::from_str(&panic_res).expect("valid panic json");
        assert_eq!(panic_json["ok"], serde_json::json!(false));
        assert_eq!(panic_json["tainted"], serde_json::json!(true));

        // Subsequent non-reset guarded call must refuse cleanly while tainted
        let blocked = run_guarded(99, false, || 42);
        assert_eq!(blocked, 99);

        // Reset restores execution cleanly
        assert!(reset_tainted_latch());
        let recovered = probe_capabilities_inner(false);
        let rec_json: serde_json::Value = serde_json::from_str(&recovered).expect("valid recovery json");
        assert_eq!(rec_json["ok"], serde_json::json!(true));
        assert_eq!(rec_json["tainted"], serde_json::json!(false));
    }
}
