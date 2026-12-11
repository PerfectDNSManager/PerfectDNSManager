plugins { `java-library` }
java { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
dependencies {
    api("net.sourceforge.streamsupport:android-retrofuture:1.7.4")
    api("tech.kwik:kwik:0.12.5")
    testImplementation("junit:junit:4.13.2")
}
