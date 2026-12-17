# Third-party notices and attribution

WPS Audit bundles prebuilt arm64 Android binaries in `app/src/main/assets/wpsbin/`
so the audit engine can run on a rooted device without downloading anything at
runtime. Those components keep their upstream copyrights and licenses. The MIT
license in this repository's `LICENSE` applies only to the original app source
code, not to these bundled binaries.

## Bundled components

| File(s) | Upstream project | Reported identity / notes | Upstream license |
| --- | --- | --- | --- |
| `wpa_supplicant`, `wpa_cli_n` | [wpa_supplicant / hostap](https://w1.fi/wpa_supplicant/) | Android arm64 builds used for the WPS enrollee/registrar exchange and control interface | BSD-3-Clause |
| `pixiedust` | [wiire-a/pixiewps](https://github.com/wiire-a/pixiewps) | Binary identifies itself as `Pixiewps ... WPS pixie-dust attack tool`, `Copyright (c) 2015-2017, wiire`; used for the offline recovery step only | GPL-3.0-or-later |
| `iw` | [linux-wireless/iw](https://git.kernel.org/pub/scm/linux/kernel/git/jberg/iw.git) | Used only for root `iw dev wlan0 scan` capability discovery | ISC |
| `libnl-3.so`, `libnl-genl-3.so`, `libnl-route-3.so` | [libnl](https://www.infradead.org/~tgr/libnl/) | Runtime libraries required by the networking tools | LGPL-2.1 |
| `libcrypto.so.3`, `libssl.so.3` | [OpenSSL](https://www.openssl.org/) | OpenSSL 3 runtime libraries required by the bundled tools | Apache-2.0 |
| `wps_ctrl` | Original helper for this project | Minimal `AF_UNIX`/`SOCK_DGRAM` client for the wpa_supplicant control socket; compiled from `wps_ctrl.c` with Android NDK r26d | MIT (same as this project) |
| `wpa_supplicant.conf` | Project configuration | Contains `ctrl_interface_group=wifi` for the extracted supplicant instance | MIT (same as this project) |

The exact prebuilt binaries were extracted from the installed WPS WPA Tester
package for local interoperability testing on Android. The upstream projects
above are the authoritative sources for source code, copyright notices, and
license texts.

## Distribution obligations

- **Pixiewps / `pixiedust` is GPL-3.0-or-later.** If you redistribute an APK or
  another build containing this binary, comply with GPLv3 (including providing
  the corresponding source and license notices as required). Contacts for
  upstream source are listed in the upstream repository.
- **libnl is LGPL-2.1.** Redistribution should preserve the LGPL notice and
  allow replacement of the library as required by that license.
- **OpenSSL 3 is Apache-2.0.** Preserve the license and NOTICE information from
  the upstream OpenSSL distribution.
- **wpa_supplicant is BSD-3-Clause** and **iw is ISC**. Preserve their
  copyright and permission notices in redistributed copies.
- If you replace or rebuild these binaries yourself, update this file with the
  exact versions and source revisions you used.

## Upstream license references

- wpa_supplicant / hostap: <https://w1.fi/wpa_supplicant/>
- Pixiewps: <https://github.com/wiire-a/pixiewps>
- iw: <https://git.kernel.org/pub/scm/linux/kernel/git/jberg/iw.git>
- libnl: <https://www.infradead.org/~tgr/libnl/>
- OpenSSL: <https://www.openssl.org/source/license.html>
- GNU GPL v3: <https://www.gnu.org/licenses/gpl-3.0.html>
- GNU LGPL v2.1: <https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html>
- Apache License 2.0: <https://www.apache.org/licenses/LICENSE-2.0>
