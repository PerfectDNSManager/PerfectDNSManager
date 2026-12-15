plugins { `java-library` }
java { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
dependencies {
    api("net.sourceforge.streamsupport:android-retrofuture:1.7.4")
    api(libs.tech.kwik.kwik)
    testImplementation(libs.junit.junit)
}
