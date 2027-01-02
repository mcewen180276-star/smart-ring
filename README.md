# Smart Ring Studio V1.0.5
Native Android 12+ (package `com.mike.ring`, version code 15). This is a source project for your usual GitHub Actions build, not a precompiled APK.

## V1.0.5 — Studio visual refresh

- New Midnight dashboard inspired by Mike's mockups: sleep and heart-rate headline cards, colour-coded metric icons, mint sync control, steps / oxygen / HRV / skin temperature and today's completed workouts. Tap a metric to see its history.
- Sleep: large actual sleep duration, comparison with earlier records in the previous 30 calendar days, proportional stage bar, real stage durations, bedtime / wake time / recorded interval, metric chips and lavender trend bars with the latest plotted day in mint. The existing optional Friday/Saturday-night exclusion is respected. Missing readings are blank, not fabricated; partial stage data is labelled.
- Health: selected reading and gradient charts, compact history controls, selectable readings and the existing guide. Classes: prominent timer, heart rate and sample status. Settings and navigation share the same rounded-card and button styling. All six themes remain available.
- No changes to the ring protocol, class recording service, stored readings/schema, pairing, package or signing configuration. Build with the existing GitHub secrets and install over the current APK. Only display logic and version metadata have changed.
- Run the included JVM tests and workout-query tests. The Android build and physical-device layout/connection verification must still be completed in GitHub Actions and on the phone/tablet.

## V1.0.4 — Continuous class recording and Today workouts

- The Today screen now shows classes completed on the current local calendar date (by finish time), total completed duration, and each workout's duration, recorded mean/peak BPM and number of valid live samples. Tap a workout for its graph. Saved classes without readings remain visible and explicitly say no live HR recorded. Previously saved workouts are included without database migration.
- Class capture uses its own foreground-service stream, separate from spot measurements. It begins with the documented QRing-family realtime-heart-rate selector 6, sends realtime requests every five seconds, and tries continue/legacy polling and a bounded stop/restart if no valid pulse arrives. It then rotates through the ordinary HR selector 1 and its older start variant. Only plausible, checksum-valid BPM on the primary UART is saved. Raw optical waveform or error packets are not BPM. Exact cadence depends on the firmware and sensor contact; the R10 hardware has not yet been tested with these new commands.
- Class recording continues after locking the screen or moving to the choreography app, subject to Android keeping the existing foreground service alive. A pause/finish cancels outstanding measurement requests; reconnect restarts capture. Data gaps remain visible and are not filled with invented values. Standalone measurements still time out independently. The workout timer continues while the sensor reconnects.
- Class screen shows current BPM, live sample count and age of the latest reading; no previous BPM is presented as live after the sensor falls silent. Class history no longer rebuilds for each HR update.
- No package, signing key, Bluetooth pairing/discovery or database schema change. Update over V1.0.3 using the existing GitHub secrets. Older class records are retained; the update cannot recover missing historic live samples.
- **Hardware test:** start a class in Practice mode with the ring comfortably snug. Wait for BPM and watch the saved sample count increase for at least two minutes, including with the screen locked. Finish & save; confirm the Today workout row and tap it for the chart. If no valid readings arrive, share More > Bluetooth diagnostic log after the test, rather than resetting or re-pairing. Firmware protocol references: [Colmi data request and realtime HR](https://colmi.puxtril.com/commands/), [modern real-time start/continue/stop](https://tahnok.github.io/colmi_r02_client/colmi_r02_client/real_time.html), [older HR start and poll variant](https://tahnok.github.io/colmi_r02_client/colmi_r02_client/real_time_hr.html). These are protocol references, not verification on this particular R10.

## V1.0.3 — Understanding your readings

Built from the working V1.0.2 direct-connection project. Bluetooth service, discovery, protocol decoding, database, Health Connect import, chart rendering, app package and existing signing configuration are unchanged. Install as an update with the same GitHub signing secrets; do not uninstall, forget or re-pair the ring. Make an optional backup first.

- Today, Health and Settings have a **Readings guide**, covering all 14 graph metrics and class readings. Each guide gives the meaning, useful context, how to follow trends, practical suggestions, device limits and links to published information.
- Health and Sleep charts have a compact explanation, a measurement-specific data-quality note, and a detailed guidance button. Where available, compare the recorded mean (or total for steps/distance) with the immediately preceding equal-length calendar window, using the **same source**. Both sample counts are shown. Partial days, sparse data and unequal coverage can affect comparisons; missing readings are not zero. These are descriptive summaries, not personalised medical assessments or alerts.
- Classes and saved session details link to class-specific guidance on sampled heart rate, activity, effort and recovery. There is no automatic training prescription.
- The HRV proxy and stress index have no assigned normal ranges. Skin temperature is not core temperature, and ring sleep stages and oxygen readings are estimates. General clinical context is explicitly distinguished from device-specific targets. Symptoms take priority over the ring. Guidance is local, offline and available even when the ring is disconnected.
- Sources linked inside the app include the [British Heart Foundation](https://www.bhf.org.uk/informationsupport/heart-matters-magazine/medical/ask-the-experts/heart-rate-exercise), [FDA pulse oximetry guidance](https://www.fda.gov/consumers/consumer-updates/pulse-oximeter-basics), [Cleveland Clinic HRV](https://my.clevelandclinic.org/health/diseases/21773-heart-rate-variability-hrv), [NHS adult activity](https://www.nhs.uk/live-well/exercise/physical-activity-guidelines-for-adults-aged-19-to-64/), [NHS inform sleep](https://www.nhsinform.scot/illnesses-and-conditions/mental-health/insomnia), [NIH sleep stages](https://www.nhlbi.nih.gov/health/sleep/stages-of-sleep) and [AASM consumer sleep technology](https://pmc.ncbi.nlm.nih.gov/articles/PMC5940440/). External links need a browser and internet connection.
- Run `bash tests/run.sh` for the protocol, discovery and reading guide checks. Full Android compilation and signed APK creation occur in GitHub Actions; on-device UI verification remains necessary.

## V1.0.2 direct connection

QRing confirmed the user's R10 is working, but the phone's scan did not show its address. This update adds a manual Bluetooth-address connector and includes ring-like devices already known to Android in the scan screen. The device-specific address is not embedded in the source or APK.

- Install the new signed APK over V1.0.1 using the existing GitHub secrets.
- Open QRing to find the ring's exact Bluetooth MAC address on Me; charge the ring if needed. Force-stop QRing and any other ring app on phones/tablets that may be connected. Do not unbind or factory-reset.
- In Smart Ring Studio open More > Connect by Bluetooth address and paste the address. Android will attempt a connection even if the device is not visible in scan results. On Android 13+ the client tries Android's default address handling, then public and random address modes if necessary. Each attempt may take up to 28 seconds.
- Only a device that successfully negotiates the required UART service and notifications becomes the saved ring; future auto-reconnect uses the type that worked.
- If it still cannot connect, toggle phone Bluetooth off/on, keep ring near the phone, retry, then share the diagnostic log. A direct connection cannot override another connected app/device or a ring that is not reachable.
- Test result in preparation: 22 protocol checks + 28 discovery/address checks passed; full APK compilation still runs on GitHub Actions and physical connection needs testing.

## V1.0.1 connection fix (28 December 2026)

The latest diagnostic showed only generic BLE services and service FEE9, not the R10 UART and history services. V1.0 could select any R-prefixed device and save its address before discovering the correct protocol. This version fixes that behavior.

1. Update over V1.0 using the existing repository secrets (do NOT generate another key or uninstall the working installation).
2. In More, choose **Forget saved ring** if V1.0 remembered the wrong device. This preserves readings and classes.
3. Open the original QRing app temporarily to confirm your real ring's Bluetooth name and address (if displayed); charge/wake the ring, then force-stop QRing on this and other connected devices. Disable and re-enable phone Bluetooth if necessary.
4. In Smart Ring Studio, tap **Scan for ring** and select the candidate matching QRing. The app prioritizes known advertised services, shows the address suffix and signal strength, and will only save a device after discovering the supported UART characteristics and subscribing to notifications. R1 alone is not considered a likely ring.
5. If the ring is not listed, tap **Scan all devices** and select its exact matching name/address. Unknown devices remain unverified, and FEE9 alone will not be accepted as the R10 protocol.
6. If the matching device still fails, share Bluetooth diagnostics and a screenshot of QRing's device information. The new diagnostics include candidate identity and service characteristic UUIDs. This is not an implementation of the unrelated FEE9 protocol.

The 22 original protocol checks and 15 new discovery rule checks run in GitHub Actions. Physical Bluetooth testing is still required.

## IMPORTANT: keep your data and signing identity

V0.9 used a fresh debug key on GitHub's temporary build runner. Android will only update an installed APK with the same signing identity. No new key can retrospectively match an unknown old key.

1. **Do not uninstall V0.9 yet.** In Health, tap Export heart history CSV; in Classes, tap Share session history. Save both as plain text files (e.g. heart.csv and classes.csv). Copy the exported text including the header. Keep the old data until the new installation is verified.
2. If you have the exact keystore that signed your installed V0.9, use that instead of creating a new identity. Encode it as base64, put the original password into the GitHub secret, and set alias/password secrets when different. Android retains private app data when the certificate matches. On first run V1.0 imports old CSVs and preserves preferences. The optional old raw optical stream stays in the app's private files; it is not decoded as BPM.
3. If you cannot recover the old signing key, use the separately supplied **PRIVATE signing text file**. Add the two named values as GitHub Actions repository secrets; do not upload the private file to your repo. This new key is reusable for every future version, but the first installation may require a one-time uninstall of the old APK. Export your data first. Keep the key and passwords safe permanently.
4. In your existing Smart Ring Studio repository, use Settings > Secrets and variables > Actions > New repository secret:
   - `RING_KEYSTORE_B64` (base64 keystore)
   - `RING_KEYSTORE_PASSWORD`
   - `RING_KEY_ALIAS` only if you are reusing a key with an alias other than ringstudio
   - `RING_KEY_PASSWORD` only if the key password differs from the store password
5. Upload the **contents** of this zip (including hidden .github folder) to the repository root, replacing the previous source. Do not commit signing files. The Build signed Smart Ring Studio APK workflow runs on upload, tests the protocol, builds with Gradle/SDK 35, and verifies the APK signature. Download its artifact.
6. To enable in-app updates, go to Actions > Build signed Smart Ring Studio APK > Run workflow, tick Publish versioned APK to GitHub Releases. A public release is required for the in-app unauthenticated update check. The app uses the build's GitHub repository by default; you can change it in More > Set GitHub repository. New version codes must increase and release notes must include a line `versionCode: 11` (or the future version code). The app checks for releases on opening or on demand, then lets you open the release and install the signed APK manually; Android still requires installation confirmation. The app does not silently install anything.
7. If the previous installation cannot be updated, restore the two exported files via More > Import V0.9 heart CSV / Import V0.9 class CSV after the one-time reinstall. Old summary text/raw sensor files are not exported by V0.9's share functions. From V1.0 use Create backup to retain all structured readings, classes, markers and settings.

## First run / pairing

- In Android Settings, force stop the original QRing app temporarily (do not unpair or reset the ring).
- Charge and wear the ring snugly. Open Smart Ring Studio and allow Nearby devices and notifications. In More, scan for the R-series ring and select it. Reconnect is automatic thereafter.
- Today > Sync all imports retained history. The heart-rate request uses the date format confirmed by Mike's R10 log. Other sensor requests are attempted independently; unsupported replies/timeouts are reported in More > Compatibility & diagnostics. Only valid readings appear in graphs.
- More > Set heart logging lets you explicitly request the ring's monitoring interval. Use Read monitoring to check the reported setting. Changing interval may affect battery life. The ring must accept the command for it to take effect.
- To improve background reliability on Samsung, open Settings > Apps > Smart Ring Studio > Battery and choose Unrestricted, and allow the service notification. Android may still stop the process after a force-stop, reboot, battery restrictions or user action. Reopening reconnects. The app will recover an interrupted class as paused; missing samples are not made up.

## Screens

- **Today:** latest stored ring heart rate, sleep, temperature, oxygen, stress/HRV proxy, steps, distance, sync state and class status.
- **Sleep:** actual versus recorded duration, stages, 30-day average with optional Friday/Saturday-night exclusion. Tap history graphs and select day/week/month/year or a date. The source is selectable.
- **Health:** live heart and oxygen attempts, historical charts and CSV sharing, separate sources for stored and live ring readings. No medical diagnosis or estimated readings.
- **Classes:** choose BodyCombat, BodyPump, Yoga, Pilates, Circuits, Boxercise, Gym Cardio, Seniors, Strength, Kettlebells, TRX, FitXR, walking, running, cycling, swimming or custom. Select Teaching, Practice, Participating or Off; optionally enter release/class name. Start, pause, resume, marker, finish; open saved classes for actual BPM readings, duration and track markers. If live samples were unavailable, the class may show a separately labelled graph of stored ring readings within the class window after sync. A class can start while disconnected; the timer runs but no real sensor values appear until the ring reconnects. Starting a class interrupts history sync.
- **More:** six themes, automatic history sync interval, health logging, diagnostics, JSON backup and restore via device/Drive picker, updates and integration setup.

## Health Connect (Android 14+)

Optional read-only import of the previous 29 days from permitted contributors (heart rate, sleep, steps, spot oxygen). It requires those apps to have written data to Health Connect. Sources are kept separate to avoid mixing ring and watch data. Select the relevant HC source in Health or Sleep history. No automatic export to Health Connect and no Google account is required. All stored readings remain local except when you deliberately share or back up. Revoke health permissions from Android's Health Connect settings. Do not interpret the readings as clinical measurements.

## Choreography integration contract (ring side implemented)

The separate Choreography Notes & Music app needs a sender-side update. Manual recording works without it. In Smart Ring Studio > More > Choreography connection setup, copying the private pairing token enables the receiver. Regenerating the token invalidates the previous pairing. The service must already be running (persistent notification); opening Ring Studio starts it. Send a package-targeted broadcast with the same session ID across events:

```java
Intent event = new Intent("com.mike.ring.CLASS_EVENT")
    .setPackage("com.mike.ring")
    .putExtra("token", savedPairingToken)
    .putExtra("sessionId", currentClassUuid)
    .putExtra("event", "start")
    .putExtra("kind", "BodyCombat")
    .putExtra("mode", "Practice")
    .putExtra("detail", "Release 105");
context.sendBroadcast(event);
```

Supported events: start, pause, resume, track (extra `track`), finish. The token and same ID are required; Off should not send start. Store token securely in the choreography app. No arbitrary caller can start a class without the private token. No service is launched from a background broadcast alone.

## Validation and known limitations

- Ran the independent Java protocol tests: 22 checks passed, including your captured R10 header and first heart-rate packet, no-data/error responses, checksums, incomplete day rejection and synthetic decoder cases.
- Java 17 syntax was parsed for all 6 source files; Android Manifest/drawable XML parsed. The Android SDK and Gradle are not installed in the preparation environment, so a full APK compilation is still required on GitHub Actions. Hardware/firmware-specific tests cannot be conducted remotely.
- Heart-history packets were the confirmed feature of V0.6–0.9. Live HR/SpO2, steps, distance, sleep, oxygen history, HRV proxy, stress and skin temperature remain firmware-dependent; some R10 models may not return these formats. The parser deliberately rejects unknown/incomplete replies. HRV proxy is an index, not verified RMSSD in milliseconds. Temperature is skin temperature and not core temperature. Oxygen history is a low/high range; live oxygen is spot readings. No blood pressure, blood glucose or ECG estimates are fabricated. Some data may require enabling logging or charging/wearing the ring.
- Suggested device smoke test: pair; confirm battery; run heart history; review previous days; attempt live HR for 90 seconds; start Practice BodyCombat and lock the screen for two minutes, reopen, finish and verify the saved class. Test disconnect/reconnect; then sleep/activity/oxygen/HRV/temperature separately, inspect the compatibility list, share diagnostics for any failures. Try a backup and subsequent restore. Build an update with the same signing key and verify data remains intact.

## Build / protocol sources

- Android Gradle Plugin 8.7.3, Gradle 8.9, Android SDK 35, Java 17; no external Android libraries.
- Independent tests: `bash tests/run.sh`.
- Optional local debug compile: `gradle assembleDebug` (debug signing is for testing only).
- Public protocol references: https://colmi.puxtril.com/commands/ ; https://colmi.puxtril.com/bigdata/ ; https://tahnok.github.io/colmi_r02_client/colmi_r02_client/real_time.html ; https://tahnok.github.io/colmi_r02_client/colmi_r02_client/hr_settings.html . These are reverse-engineered related ring protocols, not a guarantee for R10 firmware.
- Health Connect: https://developer.android.com/reference/android/health/connect/HealthConnectManager .
