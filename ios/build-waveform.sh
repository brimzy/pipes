#!/bin/bash
set -eu
cd "$(dirname "$0")"
mkdir -p build/rust/{iphoneos,iphonesimulator}
rustup target add aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios
for target in aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios; do
    cargo rustc --release --locked --manifest-path ../native/spectrum/Cargo.toml --target-dir build/rust --target "$target" --lib --crate-type staticlib
    cp "build/rust/$target/release/libpipes_spectrum.a" "build/rust/$target.a"
done
cp build/rust/aarch64-apple-ios.a build/rust/iphoneos/libpeaks.a
lipo -create build/rust/{aarch64-apple-ios-sim,x86_64-apple-ios}.a -output build/rust/iphonesimulator/libpeaks.a
