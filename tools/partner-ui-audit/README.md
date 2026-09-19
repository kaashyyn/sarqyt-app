# Partner demo UI audit

The test app must be an isolated simulator copy with bundle ID
`com.sarqytapp.partner.demoaudit`, built with `ApiBaseUrl=http://127.0.0.1:9`.
The unreachable backend proves the exercised demo actions do not need the API.
Never install a test build over a real partner session.

Generate the XCTest harness with XcodeGen from `project.yml` in a temporary
folder (copy Host and Tests alongside it). Run `testDemoWithoutServer` on
an iPhone 17 Pro and `testTabletDemo` on an iPad. The phone test uses a
screenshot-verified coordinate for the Compose 1.7 no-show dialog because
that dialog is absent from the XCTest accessibility tree.

Publication, editing, withdrawal, pickup validation, reset, profile, replies
and simulated signing are covered separately by:

```
./gradlew :shared:iosSimulatorArm64Test
```

XCTest text entry is not used: Compose 1.7 exposes these fields as buttons
and XCTest reports no keyboard focus. This is a test automation limitation;
these tests do not claim end-to-end keyboard-input coverage.
