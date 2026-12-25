# R8 shrinks the release build; these keep what it can't see being used.

# Names stay readable, so stack traces in shared logs need no mapping file. Shrinking does
# the real work on size.
-dontobfuscate

# Gearslip hosts other apps' car screens: their templates arrive as Bundles, and the car
# library rebuilds them by class name and reflection. Any model class an app might send has to
# survive, used by Gearslip's code or not.
-keep class androidx.car.app.** { *; }

# Speech-to-text: the native library calls back into these classes by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# WorkManager's Room database is instantiated by reflection at startup (androidx.startup
# -> WorkManagerInitializer); R8 stripped its no-arg constructor, which killed every launch
# of r159-r174 before any activity started. Keep it.
-keepclassmembers class androidx.work.impl.WorkDatabase_Impl { <init>(); }

# r229: GeckoView's JNI bridge reaches its Java classes by name; R8 must
# not rename or strip them (Pioneer's rule, carried over).
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }

# r236: the Shizuku shell process instantiates the phone-apps
# UserService by class name; R8 must not rename or strip it.
-keep class app.autospace.car.PhoneAppsVirtualService { *; }
-keep class rikka.shizuku.** { *; }
