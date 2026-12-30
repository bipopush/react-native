package com.bipodemo

import android.app.Application
import com.facebook.react.PackageList
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost
import com.bipopush.updater.BipoPushStore

class MainApplication : Application(), ReactApplication {

  override val reactHost: ReactHost by lazy {
    getDefaultReactHost(
      context = applicationContext,
      packageList =
        PackageList(this).packages.apply {
          // Packages that cannot be autolinked yet can be added manually here, for example:
          // add(MyReactNativePackage())
        },
      // OTA bundle downloaded by BipoPush, or null for the bundle inside the APK.
      jsBundleFilePath = BipoPushStore.bundleFilePath(applicationContext),
    )
  }

  override fun onCreate() {
    super.onCreate()
    // Roll back an OTA bundle that crashed before confirming notifyAppReady().
    BipoPushStore.recoverIfNeeded(this)
    loadReactNative(this)
  }
}
