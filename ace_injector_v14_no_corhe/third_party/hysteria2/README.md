# Hysteria 2 client binary

- Upstream: https://github.com/apernet/hysteria (releases published under HyNetworks/hysteria)
- Release: app/v2.13.0, asset `hysteria-android-arm64` (official build, unmodified)
- SHA-256: 13d5b85cd45e11cf02847dc2b6229d6f9a20b3cb87a00b9356cf244e3bd8db84
  (matches the release's hashes.txt)
- Shipped as app/src/main/jniLibs/arm64-v8a/libhysteria.so and executed as
  `libhysteria.so client -c <config>` from the native library directory
  (android:extractNativeLibs="true"). License: MIT.
- It exposes a local SOCKS5 inbound; the app's existing VpnService + tun2socks
  point at it, exactly like the SSH methods.
