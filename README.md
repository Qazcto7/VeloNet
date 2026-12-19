# VeloNet ⚡

**VeloNet** *(formerly known as KryptonPlus)* is an independent, unofficial fork of [Krypton](https://github.com/astei/krypton) by Andrew Steinborn (`tuxed`) for **Minecraft 26.4.1 / 26.4 (Fabric)** *(see branch `26.3` for Minecraft 26.3)*, powered by [PaperMC Velocity](https://github.com/PaperMC/Velocity) networking natives.

> **Disclaimer:** VeloNet is an independent community fork and is **not affiliated with, sponsored by, or endorsed by** Andrew Steinborn (`tuxed`) or the original Krypton project.

---

## What Upstream Krypton Does

Upstream [Krypton](https://github.com/astei/krypton) optimizes Minecraft's Netty networking stack by:
- Replacing vanilla Java `Deflater`/`Inflater` packet compression with Velocity's native `libdeflate` bindings (with JVM fallback).
- Replacing vanilla Java cipher handlers with Velocity's native OpenSSL AES-CFB8 encryption (with JVM AES-NI fallback).
- Speeding up VarInt length calculation/encoding, VarInt21 frame splitting, and UTF-8 string serialization.
- Tuning Netty's pooled allocator chunk size (`io.netty.allocator.maxOrder=9`) and preventing redundant leak detector overrides.

---

## What VeloNet Changes & Improves

VeloNet diverges significantly from upstream Krypton to provide modern mod-pack compatibility, eliminate off-heap native memory leaks, and harden the Netty pipeline across platforms:

- **Eunomia `0.3.19+` & Universal Cooperative Mixins:**
  - Verified zero-conflict compatibility with **Eunomia `0.3.19+26.4`** (custom payload injection, transport selection, and verified `1 MiB` S2C / `32511 B` C2S wire limits).
  - Uses cooperative `@Inject(HEAD, cancellable = true)` hooks in `Varint21FrameDecoderMixin` (with higher priority than PacketFixer's default injector to skip unnecessary off-heap `helperBuf` allocations), `CipherBaseMixin`, `Connection.setupCompression`/`setupInboundCompression`/`setupOutboundCompression`, and `Connection.createFrameEncoder` instead of destructive `@Overwrite`s, keeping vanilla bytecode intact for third-party mixins.
- **ViaFabricPlus `5.2.1+` Pipeline Support:**
  - Automatically reorders Netty `compress` / `decompress` handlers around `via-decoder` / `via-encoder` and maintains ViaFabricPlus's `via-flow-control` (`NoReadFlowControlHandler`) ordering on **both** combined `setupCompression` and Minecraft 26.4/26.4.1's split `setupInboundCompression` / `setupOutboundCompression` login calls without disconnects.
  - Handles negative thresholds cleanly on split inbound/outbound compression calls and supports ViaFabricPlus `5.2.1`'s protocol `778`/`779` `SessionKeyExchange` version override (`core/connection/MixinClientHandshakePacketListenerImpl`) and pre-1.17.1 `validateDecompressed` redirect.
  - Detects ViaLegacy's `vialegacy-pre-netty-length-remover` (cached via channel attribute) and seamlessly switches to unified single-buffer framing to prevent `IndexOutOfBoundsException` on `<= 1.6.4` legacy servers.
  - Preserves `KryptonPipelineEvent` signaling safely when Via pipeline handlers are active, preventing LAN server `NoSuchElementException` crashes alongside ViaFabricPlus `5.2.1`.
- **Minecraft 26.4 Zero-Copy Direct-Buffer Encryption & e4mc Compatibility:**
  - Optimizes vanilla `CipherBase.decipher` and `CipherBase.encipher` to operate directly on Netty direct `ByteBuf` NIO buffers via `Cipher.update(ByteBuffer, ByteBuffer)`, eliminating vanilla's permanently retained high-watermark `heapIn`/`heapOut` `byte[]` arrays and avoiding redundant heap-to-direct copies before native `libdeflate` decompression.
  - Preserves Minecraft 26.4's exact `SessionKeys` + random `IVPair` cipher instances and leaves `ServerLoginPacketListenerImpl` and `Connection.setEncryptionKey` untouched, ensuring 100% native compatibility with **e4mc** Dialtone and **ViaFabricPlus** `<= 1.6.4` pre-Netty encryption (can be toggled off with `-Dvelonet.disable-cipher-opt=true`).
- **PacketFixer `3.3.7+` Integration & Off-Heap Leak Fixes:**
  - Dynamically reads and clamps PacketFixer's configured packet size limit (`dev.tonimatas.packetfixer.util.Config.getDecoderSize()`) instead of hard-failing on large modded payloads.
  - Immediately releases vanilla's unused `Varint21FrameDecoder.helperBuf` at construction and bypasses PacketFixer's per-packet `@Inject(HEAD)` `Unpooled.directBuffer(...)` allocation while retaining a leak-safe cleanup guard.
  - Guards `Utf8String.write` against 32-bit signed integer overflow when PacketFixer passes large string length limits (`> Integer.MAX_VALUE / 3`).
- **Netty Lifecycle & Cross-Platform Safety:**
  - Intercepts writes on inactive channels in `write()` (`PipelineUtil.dropWriteIfInactive`) instead of returning empty output from `encode()`, eliminating Netty 4.2 `EncoderException: must produce at least one message` crashes.
  - Uses exact buffer sizing for below-threshold packets (`readable + 1`) and worst-case zlib overhead sizing (`readable + (readable >>> 12) + 32`) for large incompressible payloads in `VeloNetCompressEncoder`.
  - Ensures single-NIO-buffer compatibility (`nioBufferCount() == 1`) for `CompositeByteBuf` inputs on `JavaVelocityCompressor` (fixing Windows and Intel macOS crashes).
  - Enforces exact uncompressed byte-count verification after `inflate()` alongside zero-byte `threshold == 0` handling and a DEFLATE 1032:1 expansion-ratio zip-bomb guard.
  - Extends vanilla `CompressionDecoder` / `CompressionEncoder` directly so `instanceof` checks in other mods continue to work, while ending unused vanilla `Inflater`/`Deflater` instances immediately.
- **Additional Networking Refinements:**
  - Coalesces small packets (`<= 128` bytes) into a single buffer in `MinecraftVarintPrepender` while preserving zero-copy scatter/gather writes for larger packets.
  - Preserves Minecraft 26.4's `BandwidthDebugMonitor` (F3 network graph) metrics in `Varint21FrameDecoder`.
  - Logs real runtime diagnostics at startup (active Minecraft version, compression backend, encryption mode, effective packet cap, Netty `maxOrder`, and detected versions of ViaFabricPlus, Eunomia, PacketFixer, HyperBoost, CommonNetworking, and e4mc).
  - Removes the upstream entity tracker mixin so VeloNet stays strictly focused on the networking layer with zero conflicts alongside mods like **Fabric API `0.170.0+26.4.1`**, **Eunomia**, **Sodium**, **Lithium**, **ScalableLux**, **SiliciumX**, **HyperBoost**, **Balm / Waystones**, **Common Networking**, and **Debugify**.

---

## Compatibility & Requirements

| Requirement | Details |
| --- | --- |
| **Mod Loader** | Fabric (`Fabric Loader >= 0.19.5`) |
| **Minecraft** | `26.4.1` & `26.4` *(branch `26.3` for `26.3`)* |
| **Java** | `Java 25+` |
| **Dependencies** | None *(Fabric API is **not** required)* |
| **Environment** | Client & Server *(Singleplayer, Multiplayer, Dedicated Servers)* |
| **Drop-In Compatibility** | Declares `provides: ["krypton", "kryptonplus"]` — do not install alongside upstream **Krypton** |

---

## Building from Source

Requires **JDK 25**. All dependencies (including `com.velocitypowered:velocity-native`) are resolved directly from official Maven repositories.

```bash
./gradlew clean build
```

Built JAR files are written to `build/libs/`:
- `velonet-<version>.jar`
- `velonet-<version>-sources.jar`

---

## Credits & License

- Upstream **Krypton** mod by [Andrew Steinborn (`tuxed`)](https://github.com/astei/krypton)
- Native compression & encryption libraries by [PaperMC Velocity](https://github.com/PaperMC/Velocity)

Licensed under the **GNU Lesser General Public License v3.0 (LGPL-3.0)** — see [LICENSE](LICENSE) for full license terms.
