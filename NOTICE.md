# NOTICE

RasaNet is a rebranded distribution of the **MSN-GUARD** Android VPN client, imported as a
raw copy (not a GitHub fork) from <https://github.com/khajavy8056/Rasavpn>, which is itself
derived from MSN-GUARD by [mbm110](https://github.com/mbm110/MSN-GUARD).

## License

The whole repository is distributed under **GNU AGPL-3.0** (see [LICENSE](LICENSE)), exactly
as the upstream project was. Vendored components keep their own licenses:

- `core/quiche/` — Cloudflare quiche (BSD-2-Clause)
- `core/aether/` — the upstream Rust tunnel core
- `app/src/main/cpp/badvpn/`, `app/src/main/cpp/hev/` — badvpn / lwIP, hev-socks5-tunnel
- Psiphon, Tor, Xray-core, sing, lyrebird and the AnyTLS sidecar (`anytls/`)
- `core/lanternbridge/` — the Lantern sidecar: **Radiance, GPL-3.0**
  ([licenses/RADIANCE-GPL-3.0.txt](licenses/RADIANCE-GPL-3.0.txt)), built with the Go
  toolchain, **BSD-3-Clause** ([licenses/GO-BSD-3-CLAUSE.txt](licenses/GO-BSD-3-CLAUSE.txt)),
  which also covers the sing-box-minimal fork it links. The sidecar is a separate Android
  executable compiled from the sources in this repository by `core/lanternbridge/build-android.sh`
  during every APK build, so the corresponding source of the GPL part ships with the APK's
  source, not just alongside it.

Redistributing a modified build means keeping the source available under the same license and
keeping this attribution intact.

## What this distribution changed

Rebrand date: 2025-12-25 (AGPL-3.0 §5 asks modified files to carry a change notice).

- **Identity:** display name RasaNet, package `com.rasanet.vpn`, service classes
  `RasaNetVpnService` / `RasaNetTileService`, JNI symbols `Java_com_rasanet_vpn_*`, logcat tag
  `RASANET_AETHER`, log-export magic `RASANET-ENC-V1`, CI secret `RASANET_IDENTITY_RELAY_HMAC`.
- **Design:** an entirely new visual system, *Prism* — graphite + violet palettes
  (`GRAPHITE` / `FROST`), rewritten `styles.xml`, and a new *route and node* mark replacing the
  previous icon artwork, launcher layers, splash, notification icon, Quick Settings tiles,
  monochrome layer and the glyph drawn inside the connection dial.
- **Links:** every repository, release, badge, issue and runtime-mirror URL now points at
  <https://github.com/khajavy8056/Rasanet>.
- **Removed:** the upstream Telegram channel row (the new project does not run that channel).
- **Added:** the Lantern transport (`core/lanternbridge/`, `LanternEngine.kt`, a `LANTERN`
  case in `RasaNetVpnService`) and connection modes (`Modes.kt`). Both are new code, not
  upstream; nothing in the Aether engine or the existing transports was modified for them.
- **Unchanged:** the engine. The Rust core, the vendored packet engines, the transports, the
  relay request headers (`X-MSN-*`), the relay hostnames and every `AETHER_*` key are shipped
  exactly as they were. See "Deliberately unchanged by the rebrand" in
  [DESIGN.md](DESIGN.md#deliberately-unchanged-by-the-rebrand).

## Support

The donation addresses shown in the app and in the README belong to the upstream engine
project. They were not replaced — inventing new addresses would be misrepresentation — and the
wording around them states where the funds go.
