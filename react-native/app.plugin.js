const CAMERA = 'Take a photo to send in the chat.'

/**
 * Expo: `"plugins": [["@fellixai/react-native", { "cameraPermission": "…" }]]`. The chat offers the camera when the person
 * attaches a photo, and iOS ends an app that opens the camera without these words.
 */
module.exports = function withFellixChat(config, { cameraPermission } = {}) {
  const ios = (config.ios ??= {})
  const info = (ios.infoPlist ??= {})
  info.NSCameraUsageDescription = cameraPermission ?? info.NSCameraUsageDescription ?? CAMERA
  return config
}
