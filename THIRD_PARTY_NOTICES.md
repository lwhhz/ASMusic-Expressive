# Third-party notices

Explayer bundles the following third-party components for local audio tag reading.

## TagLib 2.3.2

- Project: https://taglib.org/ (https://github.com/taglib/taglib)
- License: GNU Lesser General Public License v2.1 or Mozilla Public License 1.1 (dual-licensed).
- Path used by Explayer: **Mozilla Public License 1.1 (MPL-1.1)**.
- Source location: `androidApp/src/main/cpp/taglib-android/third_party/taglib/`.
- License texts: `androidApp/src/main/cpp/taglib-android/third_party/taglib/COPYING.MPL` and `COPYING.LGPL`.
- Modifications: none. TagLib is compiled as a static library and accessed through Explayer's own JNI bridge (`taglib_bridge.cpp`); the bridge is licensed under the project's own license.

## utfcpp

- Project: https://github.com/nemtrif/utfcpp
- License: Boost Software License 1.0 (see `androidApp/src/main/cpp/taglib-android/third_party/taglib/3rdparty/utfcpp/LICENSE`).
- Included as a build-time header-only dependency of TagLib; not modified.