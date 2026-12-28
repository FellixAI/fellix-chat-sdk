import Intercom, { IntercomContent, IntercomEvents, Space } from '../intercom'
import { emit, native } from './react-native.mock'

const warn = jest.spyOn(console, 'warn').mockImplementation(() => {})
;(globalThis as { __DEV__?: boolean }).__DEV__ = true

beforeEach(async () => {
  await Intercom.logout()
  await Intercom.removeUserJwtProvider()
  jest.clearAllMocks()
})

describe('the Intercom names', () => {
  it('signs a person in with the token given before, and keeps the rest as attributes', async () => {
    await Intercom.setUserJwt('signed')
    expect(native.login).not.toHaveBeenCalled()
    await expect(
      Intercom.loginUserWithUserAttributes({ userId: 'u1', email: 'a@acme.com', languageOverride: 'tr', customAttributes: { plan: 'pro', tags: ['x'] } })
    ).resolves.toBe(true)

    expect(native.login).toHaveBeenCalledWith('signed')
    expect(native.setAttributes).toHaveBeenCalledWith({ plan: 'pro', user_id: 'u1', email: 'a@acme.com' })
    expect(native.setLanguage).toHaveBeenCalledWith('tr')
    expect(await Intercom.isUserLoggedIn()).toBe(true)
  })

  it('asks the token provider at sign-in', async () => {
    await Intercom.setUserJwtProvider(async () => 'fresh')
    await Intercom.loginUserWithUserAttributes({ userId: 'u1' })
    expect(native.login).toHaveBeenCalledWith('fresh')
  })

  it('falls back to the token it was given when the provider has none', async () => {
    await Intercom.setUserJwt('signed')
    await Intercom.setUserJwtProvider(async () => null)
    await Intercom.loginUserWithUserAttributes({ userId: 'u1' })
    expect(native.login).toHaveBeenCalledWith('signed')
    expect(native.setProvidesUserJwt).toHaveBeenCalledWith(true)
  })

  it('lets a sign-out win over a sign-in that still waits for its token', async () => {
    let answer: (token: string) => void = () => {}
    await Intercom.setUserJwtProvider(() => new Promise((resolve) => { answer = resolve }))
    const signingIn = Intercom.loginUserWithUserAttributes({ userId: 'u1', email: 'a@b.test' })
    await Intercom.logout()
    answer('signed')
    expect(await signingIn).toBe(false)
    expect(native.login).not.toHaveBeenCalled()
    expect(native.setAttributes).not.toHaveBeenCalled()
    expect(await Intercom.isUserLoggedIn()).toBe(false)
  })

  it('stays anonymous without a token, and says why', async () => {
    await Intercom.loginUserWithUserAttributes({ userId: 'u1' })
    expect(native.login).not.toHaveBeenCalled()
    expect(warn.mock.calls.flat().join()).toContain('signed token')
  })

  it('forgets the token with the person', async () => {
    await Intercom.setUserJwt('signed')
    await Intercom.logout()
    await Intercom.loginUserWithUserAttributes({ userId: 'u2' })
    expect(native.login).not.toHaveBeenCalled()
  })

  it('opens what Intercom opened', async () => {
    await Intercom.present()
    await Intercom.presentSpace(Space.helpCenter)
    await Intercom.presentMessageComposer('Hi')
    await Intercom.presentContent(IntercomContent.articleWithArticleId('7'))
    await Intercom.presentContent(IntercomContent.conversationWithConversationId('42'))
    expect(native.present.mock.calls.flat()).toEqual([
      { view: 'chat' }, { view: 'help' }, { view: 'composer', text: 'Hi' }, { view: 'article', id: 7 }, { view: 'conversation', id: 42 },
    ])
  })

  it('hands over the push token', async () => {
    await expect(Intercom.sendTokenToIntercom('t')).resolves.toBe(true)
    expect(native.setPushToken).toHaveBeenCalledWith('t')
  })

  it('answers false for what Fellix does not have, and says so once', async () => {
    await expect(Intercom.setUserHash('t')).resolves.toBe(false)
    await expect(Intercom.setUserHash('t')).resolves.toBe(false)
    await expect(Intercom.presentContent(IntercomContent.surveyWithSurveyId('1'))).resolves.toBe(false)
    expect(warn).toHaveBeenCalledTimes(2)
  })

  it('tells the unread count under its Intercom name', () => {
    const seen: unknown[] = []
    const subscription = Intercom.addEventListener(IntercomEvents.IntercomUnreadCountDidChange, (event) => seen.push(event))
    emit('unread', { count: 2 })
    subscription.remove()
    expect(seen).toEqual([{ count: 2 }])
  })
})
