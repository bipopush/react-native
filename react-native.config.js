// Autolinking for the Android module (iOS uses BipoPushUpdater.podspec).
module.exports = {
  dependency: {
    platforms: {
      android: {
        sourceDir: "./android",
        packageImportPath: "import com.bipopush.updater.BipoPushPackage;",
        packageInstance: "new BipoPushPackage()",
      },
    },
  },
};
