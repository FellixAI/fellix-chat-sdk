require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

Pod::Spec.new do |s|
  s.name = "FellixReactNative"
  s.version = package["version"]
  s.summary = package["description"]
  s.homepage = package["homepage"]
  s.license = package["license"]
  s.author = package["author"]
  s.platforms = { ios: "15.1" }
  s.swift_version = "5.9"
  s.source = { http: "https://registry.npmjs.org/@fellixai/react-native/-/react-native-#{s.version}.tgz" }
  s.source_files = "ios/**/*.{h,mm,swift}"
  s.private_header_files = "ios/**/*.h"
  s.resource_bundles = { "FellixChatPrivacy" => ["ios/core/PrivacyInfo.xcprivacy"] }
  s.pod_target_xcconfig = { "DEFINES_MODULE" => "YES" }
  install_modules_dependencies(s)
end
