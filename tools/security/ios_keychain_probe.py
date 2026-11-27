#!/usr/bin/env python3
"""Run real Shared.framework Keychain checks inside an isolated iOS app.

Bare Kotlin/Native test executables cannot access the simulator's Keychain service.
Build :shared:linkDebugFrameworkIosSimulatorArm64 (or IosX64) before running this.
Simulator entitlements are embedded at link time, as in Xcode simulator builds;
no development certificate or production Keychain access group is used.
No Sarqyt app, accounts, or production network calls are used.
"""
import argparse
import json
import pathlib
import platform
import plistlib
import subprocess
import tempfile
import time


def run(*args):
    return subprocess.check_output(args, text=True, timeout=180).strip()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--device", help="Optional existing simulator; never deleted by this script")
    args = parser.parse_args()
    root = pathlib.Path(__file__).resolve().parents[2]
    arch = "arm64" if platform.machine() == "arm64" else "x86_64"
    target = "iosSimulatorArm64" if arch == "arm64" else "iosX64"
    frameworks = root / "shared/build/bin" / target / "debugFramework"
    if not (frameworks / "Shared.framework/Shared").exists():
        raise SystemExit(f"Build the {target} debug framework first")
    device = args.device
    owned = not device
    bundle = "com.sarqyt.security-keychain-probe"
    try:
        if not device:
            available = json.loads(run("xcrun", "simctl", "list", "devices", "available", "-j"))["devices"]
            runtime, template = next((runtime, d) for runtime, devices in available.items()
                                     for d in devices if ".iOS-" in runtime and "iPhone" in d["name"])
            device = run("xcrun", "simctl", "create", "Sarqyt Keychain Probe", template["deviceTypeIdentifier"], runtime)
        states = json.loads(run("xcrun", "simctl", "list", "devices", "-j"))["devices"]
        current = next(d for devices in states.values() for d in devices if d["udid"] == device)
        if current["state"] != "Booted":
            run("xcrun", "simctl", "boot", device)
        run("xcrun", "simctl", "bootstatus", device, "-b")
        with tempfile.TemporaryDirectory(prefix="sarqyt-keychain-probe-") as temp:
            temp = pathlib.Path(temp)
            app = temp / "KeychainProbe.app"
            app.mkdir()
            plist = dict(CFBundleIdentifier=bundle, CFBundleName="KeychainProbe", CFBundleExecutable="KeychainProbe",
                         CFBundlePackageType="APPL", CFBundleVersion="1", CFBundleShortVersionString="1.0",
                         MinimumOSVersion="17.2", LSRequiresIPhoneOS=True, UIDeviceFamily=[1, 2], UILaunchScreen={})
            (app / "Info.plist").write_bytes(plistlib.dumps(plist))
            swift = temp / "Probe.swift"
            swift.write_text('''import UIKit
import Shared

@main
class Probe: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let storage = PrivateDataStorage.shared
        let a = "probe-a", b = "probe-b"
        var checks: [String: Bool] = [:]
        storage.remove(key: a); storage.remove(key: b)
        checks["absent"] = storage.load(key: a) == nil
        storage.save(key: a, value: "private test value")
        storage.save(key: b, value: "independent value")
        checks["read"] = storage.load(key: a) == "private test value"
        storage.save(key: a, value: "updated value")
        checks["update"] = storage.load(key: a) == "updated value"
        checks["isolated"] = storage.load(key: b) == "independent value"
        let boundedCache = String(repeating: "x", count: 128 * 1024)
        storage.save(key: a, value: boundedCache)
        checks["cache_capacity"] = storage.load(key: a) == boundedCache
        storage.remove(key: a)
        checks["erase"] = storage.load(key: a) == nil
        storage.remove(key: a)
        checks["erase_isolated"] = storage.load(key: b) == "independent value"
        storage.remove(key: b)
        let output = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("keychain-result.json")
        try! JSONSerialization.data(withJSONObject: checks, options: [.sortedKeys]).write(to: output)
        return true
    }
}
''')
            # Simulator Security.framework reads this Mach-O section. Putting iOS
            # entitlements in a macOS code signature instead prevents the process starting.
            entitlements = temp / "simulator-entitlements.plist"
            entitlements.write_bytes(plistlib.dumps({
                "application-identifier": "PROBETEAM1." + bundle,
                "keychain-access-groups": ["PROBETEAM1." + bundle],
            }))
            sdk = run("xcrun", "--sdk", "iphonesimulator", "--show-sdk-path")
            run("xcrun", "--sdk", "iphonesimulator", "swiftc", str(swift), "-parse-as-library", "-target", f"{arch}-apple-ios17.2-simulator", "-sdk", sdk,
                "-F", str(frameworks), "-framework", "Shared", "-framework", "UIKit", "-framework", "Security",
                "-lc++", "-lsqlite3", "-Xlinker", "-dead_strip",
                "-Xlinker", "-sectcreate", "-Xlinker", "__TEXT", "-Xlinker", "__entitlements", "-Xlinker", str(entitlements),
                "-o", str(app / "KeychainProbe"))
            run("codesign", "--force", "--sign", "-", str(app))
            run("xcrun", "simctl", "install", device, str(app))
            container = pathlib.Path(run("xcrun", "simctl", "get_app_container", device, bundle, "data"))
            result = container / "Documents/keychain-result.json"
            if result.exists():
                result.unlink()
            stdout = temp / "probe.log"
            with stdout.open("w") as log:
                process = subprocess.Popen(["xcrun", "simctl", "launch", "--terminate-running-process", "--console", device, bundle],
                                           stdout=log, stderr=subprocess.STDOUT)
                deadline = time.monotonic() + 30
                while not result.exists() and time.monotonic() < deadline and process.poll() is None:
                    time.sleep(0.25)
                subprocess.run(["xcrun", "simctl", "terminate", device, bundle], capture_output=True)
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    process.terminate()
                    process.wait(timeout=5)
            if not result.exists():
                print(stdout.read_text()[-8000:])
                raise SystemExit("Probe app did not produce a result; see simulator crash logs")
            checks = json.loads(result.read_text())
            print(json.dumps(checks, sort_keys=True))
            if not checks or not all(checks.values()):
                raise SystemExit("Keychain integration check failed")
    finally:
        if device:
            subprocess.run(["xcrun", "simctl", "uninstall", device, bundle], capture_output=True)
        if owned and device:
            subprocess.run(["xcrun", "simctl", "shutdown", device], capture_output=True)
            subprocess.run(["xcrun", "simctl", "delete", device], capture_output=True)


if __name__ == "__main__":
    main()
