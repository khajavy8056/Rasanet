# RasaNet Android design contract

## Intent

RasaNet should feel like a calm, trustworthy dark Android system tool. The home screen is a
single-purpose connection console: the connection state is visible at a glance, the main
action is physically obvious, and live connection facts (exit IP, country, data, duration)
are readable without scrolling.

This is RasaNet's own visual system. Any third-party app is an interaction reference only;
do not copy its code, wording, logo, or branding.

## Brand

- **Name:** RasaNet — from *rasa* (route) and *net* (network). Always written `RasaNet` in
  prose and UI (never `Rasa Net`, `RASANET`, or `Rasanet`), except where a platform requires
  all caps. The one deliberate exception is the GitHub slug, `khajavy8056/Rasanet`, which is
  fixed by the repository URL.
- **Package / applicationId:** `com.rasanet.vpn`. This is the permanent identity of the app;
  changing it again means users lose profiles, the VPN consent grant, and the Quick Settings
  tile binding.
- **Mark:** *route and node* — a single smooth route line running from a hollow **start
  node** (bottom-left) through a small **relay node**, ending in a filled **destination node**
  (top-right) that carries the glow. It reads as one path finding its way to a working exit,
  which is exactly what the engine does behind it.
- **Wordmark:** none. The brand lives on the launcher icon, the splash plate, the
  notification and the About page. It is not repeated above the connect button.

### Palette

Two palettes, both shipped, both user-selectable (`AppAppearance.Mode`, persisted under
`theme_mode`). Every value below is mirrored in `res/values/styles.xml` so framework-painted
surfaces (dialogs, edit-text handles, the pre-inflate window) cannot drift from the Kotlin UI.

**Graphite** — the default, dark half of Prism:

| role | value | notes |
|---|---|---|
| canvas | `#0A0A0F` | near-black graphite with a violet cast, not pure black |
| surface | `#14141B` | raised card |
| surface variant | `#1C1C26` | recessed row, unselected chip |
| ink | `#ECECF3` | 16.8:1 on canvas |
| muted | `#A0A0B5` | 7.7:1 |
| faint | `#85859B` | 5.0:1 — tertiary only |
| divider | `#262632` | hairline |
| **primary** | **`#8B7CFF`** | violet brand accent, 6.0:1 as text |
| primary container | `#0A0A0F` | ink on a violet fill (6.0:1); white would be 2.6:1 |
| selected surface | `#0A0A0F` | recess + violet outline, never a filled plate |
| connected | `#4FD69C` | "tunnel is up", 10.7:1 |
| download accent | `#3ECFC0` | teal |
| upload accent | `#B9A2FF` | lavender |
| amber / danger | `#F5C46B` / `#FF6B7F` | in-progress / failure |
| glow frames | `#6E8BFF` (indigo) · `#B99CFF` (lavender) | card outlines only, lit in every state |

**Frost** — the light half:

| role | value | worst-case contrast quoted |
|---|---|---|
| canvas | `#F3F3F8` | — |
| surface | `#FFFFFF` | — |
| surface variant | `#F7F7FC` | — |
| ink | `#15151C` | 15.4:1 |
| muted | `#55556B` | 6.1:1 |
| faint | `#62627A` | 5.0:1 |
| divider | `#E3E3EE` | — |
| primary | `#6C5CE7` | shapes only (4.9:1 on white) |
| primary text | `#4C3BC9` | 6.4:1 |
| selected surface | `#EDEAFC` | pale violet wash |
| connected / text | `#0E8F5F` / `#0B7A50` | 4.5:1 |
| download / text | `#0C8F84` / `#0A7069` | 5.0:1 |
| upload / text | `#5A46C8` / `#4A38B5` | 7.0:1 |
| amber text | `#734B00` | 6.5:1 |
| danger text | `#B3261E` | 5.5:1 |
| glow frames | `#2A5FD6` · `#6D4AE0` | card outlines |

Rules that keep the pair honest:

1. **Vivid for shapes, dark for letters.** Every accent has a `…Text` sibling. On Graphite
   they are identical (the vivid values already clear 4.5:1); on Frost the text sibling is
   darkened until it clears 4.5:1 against the card, the page *and* a selected row.
2. **Depth inverts, it does not recolour.** Dark builds depth from a white specular highlight
   on the top edge; light drops the specular, adds an outer shadow, and puts the hairline at
   the bottom. This lives in `Sculpt.Lighting`, carried on the palette.
3. **No gradients as brand.** Sculpt's body gradients exist to fake glass. Nothing else is
   gradient-filled, and violet is never used as a full-page wash.

![RasaNet — Prism design sheet](docs/design-preview.png)

## Icon and splash

- Artwork: `docs/logo.png` (1024²) is the master, `docs/logo-512.png` the downsample.
- Adaptive icon layers in `res/drawable-nodpi/`:
  - `rasanet_icon_bg.png` — flat graphite plate, exactly the artwork's border tone, so the
    foreground's outer edge is invisible behind any launcher mask.
  - `rasanet_icon_fg.png` — the mark alone, transparent, sized to fit inside the inscribed
    circle of the 66/108dp guaranteed window. The mark is diagonal, so fitting the *circle*
    and not the square is what stops a round launcher from shaving the start node.
- `rasanet_splash_logo.png` — the mark on a rounded graphite plate, so the splash reads the
  same over either window background.
- `res/drawable/ic_launcher_monochrome.xml` — the mark as a vector, authored on the same 24×24
  grid as the status-bar icon and scaled by 66/24 into the 108dp canvas.
- Glyph geometry (24×24): route line `M6.9,17.8 C9.7,16.8 10.9,15.1 12.1,13.7 C13.7,12.1
  15.4,10.7 17.4,7.3`, stroke 1.9 round-cap; start ring r=1.95 at (5.05,18.9); relay node
  r=1.55 at (12.2,13.4); destination node r=2.45 at (18.25,5.8). Keep those proportions —
  the RasaNet mark is a route, not a chain of equal dots.

## Home screen

- Keep the top of the screen quiet: no logo, no wordmark, no decorative cards.
- Put the circular connection control at the visual centre. It is the only large, filled
  control on the screen and has a minimum 176dp target.
- Place the selected connection status immediately below the circle.
- The app is VPN-mode only; there is no mode selector. The protocol picker is the single
  outlined, full-width control beneath the status, and it is disabled while a tunnel is active.
- Use real connection wording only: `Not connected`, `Connecting`, `Connected`, and
  `Connection failed`. Do not claim protection before the core reports it is running.
- The control uses the violet primary while idle or connecting, the connected green while
  connected, and red only after a reported connection failure.

## Motion and feedback

- A press scales the circular control to 97% for 90ms, then returns over 180ms with a
  strong ease-out. State changes redraw the ring and icon rather than moving the layout.
- Use Android's standard context-click haptic on an intentional connection tap.
- Keep motion under 300ms and restricted to transform, alpha, and the control's own drawing.
- Latency keeps its normal graph while probing. After each returned `N ms`, lift and settle the
  graph over 280ms without moving surrounding content.
- Respect Android accessibility: every interactive element has a clear content description;
  colour never carries state alone (the disconnected Quick Settings tile is grey *and*
  slashed).

## Guardrails

- No copied third-party assets, names, code, screenshots, or branding.
- No gradients as decoration, no oversized text, no fake statistics, no nested-card
  dashboards.
- No extra UI libraries for this first screen. Add Jetpack Compose or Material dependencies
  only when the app grows enough screens to justify that migration.

## Deliberately unchanged by the rebrand

The engine and the wire protocol are *not* part of the skin. These stay exactly as they were,
and a future cleanup should not "fix" them:

- `core/aether/`, `core/quiche/`, `anytls/` and the native engines — the core is untouched by
  design; RasaNet ships the same engine it was forked from.
- `aether.toml` / `aether-masque*.toml` filenames and every `AETHER_*` environment key.
- `X-MSN-Timestamp`, `X-MSN-Nonce`, `X-MSN-Signature`: request headers the identity relay
  authenticates. The relay is a deployed service that is not built from this repository;
  renaming the headers would silently break identity provisioning.
- `https://msnguard-identity-relay-*.msnguard-edge-*.workers.dev`: the relay endpoints
  themselves.
- Third-party identities and URLs (Psiphon, Tor, Xray, badvpn, hev, sing, quiche, Free-Configs,
  FCAE) — they are not ours to rename.

Everything else — package, services, UI classes, resources, themes, log format magic
(`RASANET-ENC-V1`), CI secret names, repository URLs — carries the RasaNet name.
