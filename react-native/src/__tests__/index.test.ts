import { FellixChat, FellixChatError } from '../index'
import { emit, native } from './react-native.mock'

beforeEach(() => jest.clearAllMocks())

describe('FellixChat', () => {
  it('hands each landing to the native side', async () => {
    await FellixChat.present()
    await FellixChat.presentHelpCenter()
    await FellixChat.presentBooking()
    await FellixChat.presentComposer('Hi')
    await FellixChat.presentComposer('  ')
    await FellixChat.presentConversation('42')
    await FellixChat.presentArticle(7)
    await FellixChat.presentChatButton('branded-app')
    await FellixChat.presentChatButton(' branded-app ', 'Hi')

    expect(native.present.mock.calls.flat()).toEqual([
      { view: 'chat' }, { view: 'help' }, { view: 'booking' }, { view: 'composer', text: 'Hi' }, { view: 'chat' },
      { view: 'conversation', id: 42 }, { view: 'article', id: 7 },
      { view: 'button', key: 'branded-app' }, { view: 'button', key: 'branded-app', text: 'Hi' },
    ])
  })

  it('refuses a chat button without a key', async () => {
    await expect(FellixChat.presentChatButton('  ')).rejects.toMatchObject({ code: 'invalid_argument' })
    expect(native.present).not.toHaveBeenCalled()
  })

  it.each(['', 'abc', '-1', 0, 1.5, NaN])('refuses %p as an id', async (id) => {
    await expect(FellixChat.presentConversation(id)).rejects.toMatchObject({ name: 'FellixChatError', code: 'invalid_argument' })
    expect(native.present).not.toHaveBeenCalled()
  })

  it('names the native refusals and calls the rest unknown', async () => {
    native.login.mockRejectedValueOnce(Object.assign(new Error('Call configure first.'), { code: 'not_configured' }))
    await expect(FellixChat.login('x')).rejects.toEqual(new FellixChatError('not_configured', 'Call configure first.'))
    native.login.mockRejectedValueOnce(Object.assign(new Error('Odd'), { code: 'EUNSPECIFIED' }))
    await expect(FellixChat.login('x')).rejects.toMatchObject({ code: 'unknown', message: 'Odd' })
  })

  it('sends plain values only', async () => {
    await FellixChat.setAttributes({ plan: 'pro', seats: 3, trial: false, bad: NaN, list: [1] as never })
    expect(native.setAttributes).toHaveBeenCalledWith({ plan: 'pro', seats: 3, trial: false })
  })

  it('tells the unread count until the listener is removed', async () => {
    const counts: number[] = []
    const subscription = FellixChat.onUnreadCountChange((count) => counts.push(count))
    emit('unread', { count: 2 })
    subscription.remove()
    emit('unread', { count: 3 })

    expect(counts).toEqual([2])
    expect(await FellixChat.getUnreadCount()).toBe(4)
  })

  it('takes the links only while somebody listens', () => {
    const first = FellixChat.onLink(() => {})
    const second = FellixChat.onLink(() => {})
    expect(native.setHandlesLinks.mock.calls).toEqual([[true]])
    first.remove()
    first.remove()
    expect(native.setHandlesLinks.mock.calls).toEqual([[true]])
    second.remove()
    expect(native.setHandlesLinks.mock.calls).toEqual([[true], [false]])
  })

  it('answers each question for a token, also when the app cannot', async () => {
    const settle = () => new Promise((resolve) => setImmediate(resolve))
    await FellixChat.setUserJwtProvider(async () => 'fresh')
    emit('jwt', { id: 'a' })
    await settle()
    await FellixChat.setUserJwtProvider(() => { throw new Error('offline') })
    emit('jwt', { id: 'b' })
    await settle()
    await FellixChat.setUserJwtProvider(null)
    emit('jwt', { id: 'c' })
    await settle()

    expect(native.answerUserJwt.mock.calls).toEqual([['a', 'fresh'], ['b', null]])
    expect(native.setProvidesUserJwt.mock.calls).toEqual([[true], [true], [false]])
  })
})
