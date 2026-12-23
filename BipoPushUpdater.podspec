require 'json'

package = JSON.parse(File.read(File.join(__dir__, 'package.json')))

Pod::Spec.new do |s|
  s.name         = 'BipoPushUpdater'
  s.version      = package['version']
  s.summary      = 'BipoPush over-the-air updates for React Native'
  s.homepage     = 'https://bipopush.com'
  s.license      = { :type => 'Proprietary', :file => 'LICENSE' }
  s.authors      = { 'BipoPush' => 'contact@bipopush.com' }
  s.source       = { :path => '.' }
  s.platforms    = { :ios => '13.4' }
  s.swift_version = '5.0'

  s.source_files = 'ios/*.{swift,h,m}'
  # Patches come from BipoPush's native core, prebuilt from core/ by core/build.sh (Swift: import BipoPushCore).
  s.vendored_frameworks = 'ios/BipoPushCore.xcframework'
  s.pod_target_xcconfig = { 'DEFINES_MODULE' => 'YES' }
  # Lets an Objective-C AppDelegate import BipoPushUpdater-Swift.h when pods are static libraries.
  s.user_target_xcconfig = { 'HEADER_SEARCH_PATHS' => '"${PODS_CONFIGURATION_BUILD_DIR}/BipoPushUpdater/Swift Compatibility Header"' }
  s.dependency 'React-Core'
end
