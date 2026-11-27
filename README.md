# android-wear-gestures-recognition
Android Wear Gesture Recognizer.
=================================
This combined Android Wear/Android Mobile application attempts to recognize some basic gestures/motions from a wearable.  
Several gestures are predefined (circle, line, vee, triangle) and their motion coefficients precomputed; further shapes can be trained on the phone.

Summary:
--------
Gesture recognition by analysis of wearable's motion pattern

Introduction:
------------
This combined Android Wear/Android Mobile application attempts to recognize some basic gestures/motions from a wearable by analyzing the associated Elliptic Fourier Descriptors(EFD).

Several gestures are predefined (circle, line, vee, triangle) and their motion coefficients pre-computed. (The original app also had a square, since dropped because it is hard to trace in the air.) These pre-computed gestures are applied in the classification stage of the analysis.
The app behaves in two modes: (1)it analyzes the wearable's motion/gesture, (2) it writes a file to externalstorage that contains the results of each motion analysis (i.e. a set of 8 EFD harmonics).

Details:
--------
The Android Wear component records the accelerometer, linear-acceleration and gyroscope sensors at 100 Hz with timestamps and sends them (Wearable Data Layer MessageClient, binary payload) to the phone app, which it finds through the `gesture_receiver` capability. The phone applies the original watch app's noise filter to the accelerometer stream (`LegacyGestureFilter`), so recognition sees the same input the built-in templates were recorded from; the other sensor streams are kept for future use. The Android mobile app then applies PCA(Principal Components Analysis) to reduce the dimensionality of the received 3D data to 2D for further analysis. I used a PCA algorithm based on SVD(Singular Value Decomposition), as opposed to the EVD(Eigenvalue Decomposition) alternative, because although EVD may be computationally faster, it is not guaranteed to be numerically stable. Elliptic Fourier Descriptors(EFD) of the 2D data are then computed (just the first 8 harmonics,) and compared to the set of pre-computed descriptors. EFD was chosen over other competing techniques (Hidden Markov Models, Dynamic Time Warping, Recurrent Neural Networks, etc.) due to the availability of an efficient mobile library, its speed of computation, and its rotation-, scale- and translation-invariance properties.
For those interested, the following sites contain more information about EFDs:
http://demonstrations.wolfram.com/FourierDescriptors/
https://www.youtube.com/watch?v=jMI8a9Jg8N0
http://knight.temple.edu/~lakamper/courses/cis9601_2009/etc/fourierShape.pdf
http://research.cs.tamu.edu/prism/lectures/pr/pr_l29.pdf
The PCA, SVD and matrix computations are done using Efficient Java Matrix Library (EJML, https://ejml.org/), pulled from Maven Central as `org.ejml:ejml-ddense`.

The scatter plots are drawn by a small Compose Canvas (`ScatterPlot.kt`), so no charting library is needed (earlier versions used the closed-source OrsonCharts library). The 3D view shows the raw accelerometer readings inside a gridded box with labelled X/Y/Z axes in m/s²; drag to rotate it. The 2D view is a framed chart of the PCA result (PC1/PC2) with a grid and tick labels. Pinch to zoom in either view. Grid labels show the actual sensor values, and every axis uses the same scale so the gesture's shape isn't distorted.

In summary, the gesture recognition algorithm comprises of several components:
1. collect 3D acceleration data from the wearable
2. re-dimension the 3D data to planar 2D via PCA by projecting the 3D vectors onto a 2D plane-of-best-fit
3. calculate the Fourier co-efficients(i.e. Elliptic Fourier Descriptors) of the 2D motion vectors
4. compute a "distance" metric between the measured vectors and a set of pre-computed vectors
5. sort the list of distance measures in ascending order, and pick the top one as the best match.

The EFD class was obtained from Katja Schulze's PlantoVision project (https://github.com/KatjaSchulze/PlanktoVision/tree/master/src/calc).

The original app was tested using the following combination of hardware:
- Motorola Droid Turbo ('KitKat' 4.4.4)
- Motorola "Moto 360" smart watch

The current version has been run on:
- Honor Magic V3 (Android 17)
- Samsung Galaxy Watch, SM-L505U (Wear OS 6, Android 16)

Building:
---------
Requires JDK 17 or newer and the Android SDK platform 37.2 (compileSdk; the app targets API 36); Android Studio Rabbit and its bundled JDK work out of the box (AGP 9.4, Gradle 9.6). Open the project in Android Studio, or run `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`). This produces two APKs - `mobile/build/outputs/apk/debug/mobile-debug.apk` and `wear/build/outputs/apk/debug/wear-debug.apk` - which are installed separately on the phone and the watch (the watch app is no longer bundled inside the phone APK). Both use the same applicationId so the Wearable Data Layer pairs them. Dependency versions live in `gradle/libs.versions.toml`.

Tests:
------
- JVM unit tests (no device): `./gradlew testDebugUnitTest`. For the phone app they cover the recognition maths (normalisation invariances, PCA, resampling and speed independence, classification), the template file format, and the plot's grid ticks.
- Instrumented tests for the phone app (`mobile/src/androidTest`) cover template storage on the device, messages from the watch, the ViewModel, and both screens (Compose UI tests). They use temporary storage, so the recorded templates and settings on the phone are left alone. Note that `./gradlew :mobile:connectedDebugAndroidTest` uninstalls the app afterwards, which deletes recorded templates; to keep them, install and run the tests with adb instead:
  ```
  ./gradlew :mobile:assembleDebug :mobile:assembleDebugAndroidTest
  adb -s <phone> install -r mobile/build/outputs/apk/debug/mobile-debug.apk
  adb -s <phone> install -r -t mobile/build/outputs/apk/androidTest/debug/mobile-debug-androidTest.apk
  adb -s <phone> shell am instrument -w com.dmt.gestureproject_1.test/androidx.test.runner.AndroidJUnitRunner
  ```
  The phone must be unlocked with the screen on for the UI tests.
- For the watch app, the JVM unit tests cover the motion detector (thresholds, settling, smoothing, flick arming, fixed capture window) and the ViewModel's button and auto-detect flows, using fake sensors, phone link and haptics. Its instrumented tests (`wear/src/androidTest`) run on the watch: the real sensors, vibration and phone lookup, plus the watch screen with fake hardware. Run them the same way with the `wear` APKs and `adb -s <watch>`; the watch app stores no data, so `./gradlew :wear:connectedDebugAndroidTest` is also fine (reinstall the app afterwards).

Usage:
------
To install from a computer, connect the watch with Wi-Fi debugging (Settings > Developer options > Wireless debugging, then `adb pair` and `adb connect`): https://developer.android.com/training/wearables/get-started/debugging . The phone can use USB or Wi-Fi debugging. Because both apps share an applicationId, always pass the target device to adb (`adb -s <device> install ...`) so the phone APK isn't installed on the watch or vice versa.

After pairing the Android wearable with the mobile device, install both components of the app. On the wearable UI, click the "Send2Phone" button to start capturing accelerometer data. Default capture window is 750ms (CAPTURE_WINDOW_MS in shared/GestureProtocol.kt). The watch vibrates once when capture starts and twice when it ends, and keeps the screen on in between.

Button mode: start moving the wearable through the gesture as you tap on "Send2Phone", because the fixed window starts at the tap.

Auto-detect mode (switch on the watch) removes the need to time the tap: the watch watches its gyroscope (or linear acceleration if there is no gyroscope) and, once movement starts, records the same fixed 750 ms window as the button (beginning 100 ms in, so the push-off isn't included) because that is how the classifier's templates were recorded. Hold still briefly before each gesture. With "Flick to arm" on, give a quick wrist flick first (one tick vibration), hold still, then draw the shape. One vibration marks the start, two the end, and a heavy buzz means the movement was too short to be a gesture. The thresholds in MotionGestureDetector.kt are starting values and may need tuning for a particular watch. The screen stays on while auto-detect is enabled.

On the mobile device, click the "3D-2D toggle" button to switch the scatter plot between the raw 3D accelerometer readings and the 2D shape produced by PCA.
Drag to rotate the 3D plot and pinch to zoom either plot.

Click on the "Elliptic Fourier Descriptor" button to compute the EFD harmonics (just the lowest 8 harmonics) and to obtain a classification decision. It works from either view (it switches to the 2D view first if needed), and the classification appears below the buttons.

Recognition methods:
--------------------
The phone app offers two methods (selector on the main screen):
- **Classic** - the original pipeline: the watch app's noise filter, samples in time order, compared with the 47 templates recorded in 2015.
- **Speed-independent** - uses every 100 Hz accelerometer sample (lightly smoothed) and resamples the path to 64 points equally spaced along it, before PCA and again around the 2D outline, so the descriptors describe the path's shape rather than how long was spent on each part of it. Drawing part of a gesture more slowly no longer changes the result. It is compared only with speed-independent templates, which you record yourself (below).

Note that the app classifies the wrist's acceleration trace, not the path the hand draws. Resampling removes uneven timing along that trace, but drawing faster also makes the acceleration itself larger, which resampling cannot undo; so recognition is much less sensitive to drawing speed, but not entirely immune.

Templates:
----------
Templates are plain-text data files, not code. The built-in ones live in `mobile/src/main/assets/templates/` (every `.txt` file there is loaded; each declares its method). The format is a `method:` line, then for each template a `SHAPE:` line followed by one `ax,ay,bx,by` line per harmonic, and optionally a `points:` line with the 2D outline.

Shapes: Circle, Triangle, Vee, Line and Sigmoid (an 'S'). The 2015 built-in templates cover only the first four, so Sigmoid is recognised only by the Speed-independent method, once you have recorded templates for it. Because the comparison also tries each gesture mirrored, a mirror-image S (a 'Z'-like stroke) matches Sigmoid too.

To record templates on the phone:
1. Switch **Training** on (this selects the Speed-independent method) and tap the shape to record in the **Record as** chips that appear under the switch.
2. Capture the gesture on the watch, then tap "Elliptic Fourier Descriptor". The capture is classified against the existing templates and then added as a template of the chosen shape; it is used immediately.
3. Record about 10 examples of each shape, in the capture mode you will use (button or auto-detect).

The **Templates** screen lists the built-in counts and the recorded templates with their outlines, filtered by shape (with a count per shape); you can delete single templates, or all templates of the selected shape. The same capture can't be saved twice, so send a new capture from the watch before each save. **Export** writes the recorded set to `Android/data/com.dmt.gestureproject_1/files/GESTURES/speed_independent_templates.txt` on the phone; copying that file into `mobile/src/main/assets/templates/` makes those templates built-in in the next build.

Improvements:
-------------
In order to obtain more accurate classification results, record more templates for each gesture (see Templates above).

I chose to compute only the first 8 EFD harmonics for each gesture. Perhaps increasing or decreasing the number of computed harmonics may lead to an improvement in the classification accuracy.

-Oke Uwechue, Ph.D.
