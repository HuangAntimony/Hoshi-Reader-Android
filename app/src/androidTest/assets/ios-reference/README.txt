iOS popup CSS reference fixture

Source repository: https://github.com/Manhhao/Hoshi-Reader
Source commit: b6b6a6d004cc840b6647330203675a7db3cde455
Source path: Features/Popup/popup.css
Source URL: https://github.com/Manhhao/Hoshi-Reader/blob/b6b6a6d004cc840b6647330203675a7db3cde455/Features/Popup/popup.css
SHA-256: 9657e0e4f8e5498aece81106d56825c9d6ec92eb31dac15534984fe6af02df8d
License: GPL-3.0-or-later; original copyright and SPDX notices remain in popup.css.

This is an unmodified snapshot used only by LookupPopupThemeWebViewTest.
Android's normal androidTest assets packaging includes it in the test APK;
it is not a production asset. Builds and CI never fetch or read the iOS checkout.

When adopting an upstream popup palette change, replace popup.css with the
complete unmodified upstream file, update the commit, URL and checksum here,
and run LookupPopupThemeWebViewTest's rendered color contract on a device.
Do not edit the reference colors just to match Android or copy Android's palette
into this fixture. This checks the adopted upstream snapshot, not live upstream.
