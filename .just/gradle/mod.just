set working-directory := '../..'

[doc('Build the JVM library JAR and example distribution')]
build:
    ./gradlew :lib:jvmJar :examples:assemble

[doc('Build the Android AAR and run host tests')]
android:
    ./gradlew --continue verifyAndroidProfile

[doc('Check the Android + JVM fixture and its published artifacts')]
android-fixture:
    ./gradlew --continue -PverifyAndroid verifyAndroidProfile
    ./gradlew --no-configuration-cache -PverifyAndroid -PverifyPublication verifyPublishedLibrary

[doc('Run the Android runtime smoke test on Google ApkSim')]
android-apksim:
    bash verification/run-apksim.sh

[doc('Check the public ABI against the profile baseline')]
api:
    ./gradlew :lib:checkKotlinAbi

[doc('Verify the staged publication in a separate Gradle build')]
consumer:
    ./gradlew --no-configuration-cache -PverifyPublication verifyPublishedLibrary

[doc('Generate Dokka HTML documentation')]
docs:
    ./gradlew :docs:dokkaGeneratePublicationHtml

[doc('Publish the development version to Maven Local')]
publish:
    ./gradlew :lib:publishToMavenLocal

[doc('Remove Gradle build outputs')]
clean:
    ./gradlew clean
