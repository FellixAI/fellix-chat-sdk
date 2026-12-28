const withFellixChat = require('../../app.plugin.js')

describe('the Expo plugin', () => {
  it('gives iOS the words for the camera', () => {
    expect(withFellixChat({ name: 'a' }).ios.infoPlist.NSCameraUsageDescription).toMatch(/photo/)
  })

  it('keeps the words the app already has, unless it gives others here', () => {
    const app = () => ({ ios: { infoPlist: { NSCameraUsageDescription: 'Ours', Other: 1 } } })
    expect(withFellixChat(app()).ios.infoPlist).toEqual({ NSCameraUsageDescription: 'Ours', Other: 1 })
    expect(withFellixChat(app(), { cameraPermission: 'New' }).ios.infoPlist.NSCameraUsageDescription).toBe('New')
  })
})
