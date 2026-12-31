use std::env;
use std::path::PathBuf;
use std::process::Command;

fn run_cmake(args: &[&str]) {
    let status = Command::new("cmake")
        .args(args)
        .status()
        .expect("failed to invoke cmake");
    if !status.success() {
        panic!("cmake {:?} failed with status {status}", args);
    }
}

fn find_android_ndk() -> Option<PathBuf> {
    for var in ["ANDROID_NDK_HOME", "NDK_HOME", "ANDROID_NDK_ROOT"] {
        if let Ok(val) = env::var(var) {
            let path = PathBuf::from(val);
            if path.join("build/cmake/android.toolchain.cmake").is_file() {
                return Some(path);
            }
        }
    }
    for var in ["ANDROID_HOME", "ANDROID_SDK_ROOT"] {
        if let Ok(val) = env::var(var) {
            let ndk_dir = PathBuf::from(val).join("ndk");
            if let Ok(entries) = std::fs::read_dir(ndk_dir) {
                let mut candidates: Vec<PathBuf> = entries
                    .flatten()
                    .map(|e| e.path())
                    .filter(|p| p.join("build/cmake/android.toolchain.cmake").is_file())
                    .collect();
                candidates.sort();
                if let Some(latest) = candidates.pop() {
                    return Some(latest);
                }
            }
        }
    }
    None
}

fn main() {
    let manifest_dir = PathBuf::from(env::var("CARGO_MANIFEST_DIR").unwrap());
    let cpp_dir = manifest_dir.join("cpp");
    let sdk_dir = manifest_dir.join("../../vendor/apple-auth");
    let target_os = env::var("CARGO_CFG_TARGET_OS").unwrap_or_default();
    let target_arch = env::var("CARGO_CFG_TARGET_ARCH").unwrap_or_default();
    println!("cargo:rerun-if-env-changed=ANDROID_NDK_HOME");
    println!(
        "cargo:rerun-if-changed={}",
        cpp_dir.join("CMakeLists.txt").display()
    );
    println!(
        "cargo:rerun-if-changed={}",
        cpp_dir.join("sap_bridge.cpp").display()
    );
    println!(
        "cargo:rerun-if-changed={}",
        sdk_dir.join("include/apple_auth/client_c_api.h").display()
    );
    println!(
        "cargo:rerun-if-changed={}",
        sdk_dir.join("src/client/apple_plist.cpp").display()
    );
    println!(
        "cargo:rerun-if-changed={}",
        sdk_dir.join("src/client/store.cpp").display()
    );

    let out_dir = PathBuf::from(env::var("OUT_DIR").unwrap());
    let build_dir = out_dir.join("cmake-build");
    let install_dir = out_dir.join("cmake-install");
    let profile = if env::var("PROFILE").as_deref() == Ok("release") {
        "Release"
    } else {
        "Debug"
    };

    let mut configure_args = vec![
        "-S".to_string(),
        cpp_dir.to_string_lossy().into_owned(),
        "-B".to_string(),
        build_dir.to_string_lossy().into_owned(),
        format!("-DCMAKE_INSTALL_PREFIX={}", install_dir.display()),
        format!("-DCMAKE_BUILD_TYPE={profile}"),
    ];
    if target_os == "macos" && !target_arch.is_empty() {
        let osx_arch = match target_arch.as_str() {
            "aarch64" => "arm64",
            "x86_64" => "x86_64",
            other => other,
        };
        configure_args.push(format!("-DCMAKE_OSX_ARCHITECTURES={osx_arch}"));
    } else if target_os == "android" {
        let ndk_root = find_android_ndk().unwrap_or_else(|| {
            panic!("Android NDK not found; set ANDROID_NDK_HOME or install NDK under ANDROID_HOME")
        });
        let abi = match target_arch.as_str() {
            "aarch64" => "arm64-v8a",
            "x86_64" => "x86_64",
            "arm" => "armeabi-v7a",
            "x86" => "x86",
            other => panic!("unsupported Android architecture: {other}"),
        };
        let toolchain = ndk_root.join("build/cmake/android.toolchain.cmake");
        configure_args.push(format!("-DCMAKE_TOOLCHAIN_FILE={}", toolchain.display()));
        configure_args.push(format!("-DANDROID_ABI={abi}"));
        configure_args.push("-DANDROID_PLATFORM=android-26".to_string());
        configure_args.push("-DANDROID_STL=c++_shared".to_string());
    }
    let configure_refs: Vec<&str> = configure_args.iter().map(String::as_str).collect();
    run_cmake(&configure_refs);

    let build_dir_str = build_dir.to_string_lossy().into_owned();
    let jobs = env::var("NUM_JOBS").unwrap_or_else(|_| "4".to_string());
    run_cmake(&[
        "--build",
        &build_dir_str,
        "--config",
        profile,
        "--parallel",
        &jobs,
    ]);
    run_cmake(&["--install", &build_dir_str, "--config", profile]);

    let lib_dir = install_dir.join("lib");
    println!("cargo:rustc-link-search=native={}", lib_dir.display());
    println!("cargo:rustc-link-lib=static=apple_auth_sdk");
    println!("cargo:rustc-link-lib=static=mbedx509");
    println!("cargo:rustc-link-lib=static=mbedcrypto");

    if target_os == "macos" {
        println!("cargo:rustc-link-lib=framework=CoreFoundation");
        println!("cargo:rustc-link-lib=c++");
    } else if target_os == "windows" {
        println!("cargo:rustc-link-lib=static=plist");
    } else if target_os == "android" {
        println!("cargo:rustc-link-lib=static=plist");
        println!("cargo:rustc-link-lib=c++_shared");
    } else {
        println!("cargo:rustc-link-lib=static=plist");
        println!("cargo:rustc-link-lib=stdc++");
    }
}
