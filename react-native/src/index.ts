import Native from './NativeFellixChat'

export type FellixAppearance = 'system' | 'light' | 'dark'

/** A plain value the team sees beside the person. */
export type FellixAttributes = Record<string, string | number | boolean>

export interface FellixOptions {
  /** The chat's language as a tag ("tr", "pt-BR"). Left out, it follows the app's own language. */
  language?: string
  appearance?: FellixAppearance
  /**
   * Loads the chat soon after the app starts, so it opens at once and the unread count is known. Off, it loads on the
   * first `present`, and the unread count stays 0 until then. On by default.
   */
  preloads?: boolean
  /** Fellix's own address. Changed only to test against another environment. */
  host?: string
}

/** What came with a push, as the app's push library gives it. */
export type FellixPushData = Record<string, unknown> | null | undefined

/** The same codes as the iOS and Android packages. */
export type FellixErrorCode = 'not_configured' | 'invalid_key' | 'no_presenter' | 'invalid_argument' | 'unknown'

export class FellixChatError extends Error {
  readonly code: FellixErrorCode

  constructor(code: FellixErrorCode, message: string) {
    super(message)
    this.name = 'FellixChatError'
    this.code = code
  }
}

export interface FellixSubscription {
  remove(): void
}

const CODES: readonly string[] = ['not_configured', 'invalid_key', 'no_presenter']

async function call<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run()
  } catch (error) {
    if (error instanceof FellixChatError) throw error
    const { code, message } = (error ?? {}) as { code?: string; message?: string }
    throw new FellixChatError(CODES.includes(code ?? '') ? (code as FellixErrorCode) : 'unknown', message ?? 'The chat did not answer.')
  }
}

function rowId(value: number | string): number {
  const id = typeof value === 'string' && /^\d+$/.test(value.trim()) ? Number(value) : value
  if (typeof id !== 'number' || !Number.isSafeInteger(id) || id <= 0) {
    throw new FellixChatError('invalid_argument', `"${value}" is not a Fellix id.`)
  }
  return id
}

function scalars(attributes: FellixAttributes): FellixAttributes {
  return Object.fromEntries(
    Object.entries(attributes).filter(
      ([, value]) => typeof value === 'string' || typeof value === 'boolean' || (typeof value === 'number' && Number.isFinite(value))
    )
  )
}

let jwtSubscription: FellixSubscription | null = null

const linkHandlers = new Set<(url: string) => void>()

/**
 * The Fellix chat inside your app.
 *
 *     await FellixChat.configure('wc_pk_…')
 *     await FellixChat.login(tokenFromYourServer)
 *     await FellixChat.present()
 */
export const FellixChat = {
  /** Call once, when the app starts. A second call with the same key changes nothing; another key starts over. */
  configure: (key: string, options: FellixOptions = {}) => call(() => Native.configure(key, options)),

  /**
   * Names the person with a token your server signed with the channel's identity secret. Call it on each start of the
   * app while the person is signed in: the SDK does not keep the token.
   */
  login: (userJwt: string) => call(() => Native.login(userJwt)),

  /**
   * Asked for a new token when Fellix refuses the one from `login`, as it does once it ran out in an app that stays open
   * for days. Answer null when there is none. Call it after `configure`.
   */
  setUserJwtProvider: (provider: (() => Promise<string | null>) | null) => {
    jwtSubscription?.remove()
    jwtSubscription = provider
      ? Native.onUserJwtNeeded(({ id }) => {
          const answer = (userJwt: string | null) => Native.answerUserJwt(id, userJwt).catch(() => {})
          Promise.resolve().then(provider).then(answer, () => answer(null))
        })
      : null
    return call(() => Native.setProvidesUserJwt(provider !== null))
  },

  /** The person signed out: their conversation leaves this device, and the next person starts a new one. */
  logout: () => call(() => Native.logout()),

  /** Adds to what the team sees beside the person. These are the app's claims; what must be trusted goes in the token. */
  setAttributes: (attributes: FellixAttributes) => call(() => Native.setAttributes(scalars(attributes))),

  /** Records something the person did, for targeting rules and analytics. */
  track: (name: string) => call(() => Native.track(name)),

  setLanguage: (language: string | null) => call(() => Native.setLanguage(language)),
  setAppearance: (appearance: FellixAppearance) => call(() => Native.setAppearance(appearance)),

  /** Opens the conversation the person is in, or a new one. */
  present: () => call(() => Native.present({ view: 'chat' })),
  presentHelpCenter: () => call(() => Native.present({ view: 'help' })),
  presentBooking: () => call(() => Native.present({ view: 'booking' })),

  /** Opens the message box with this text in it. The person sends it; the SDK never does. */
  presentComposer: (text = '') => call(() => Native.present(text.trim() ? { view: 'composer', text } : { view: 'chat' })),
  presentConversation: (id: number | string) => call(async () => Native.present({ view: 'conversation', id: rowId(id) })),
  presentArticle: (id: number | string) => call(async () => Native.present({ view: 'article', id: rowId(id) })),

  /**
   * Presses the chat button with this key, as its button on your website does: the button's message is sent, or `text` in
   * its place. A key the chat does not have only opens the chat.
   */
  presentChatButton: (key: string, text?: string) =>
    call(async () => {
      if (!key.trim()) throw new FellixChatError('invalid_argument', 'A chat button needs its key.')
      return Native.present({ view: 'button', key: key.trim(), ...(text?.trim() ? { text } : {}) })
    }),
  dismiss: () => call(() => Native.dismiss()),

  /**
   * The phone's push token, from the library your app takes its pushes with: Firebase's on Android, and Apple's or Firebase's
   * on iOS. Give it on each start: replies then reach the person as a push while the app is closed. Upload your key in
   * Fellix first.
   */
  setPushToken: (token: string) => call(async () => (token.trim() ? Native.setPushToken(token.trim()) : undefined)),

  /** Whether a push is the chat's, for an app that takes pushes of its own. `data` is the push's own data. */
  isFellixPush: (data: FellixPushData): boolean => data?.fellix === 'chat',

  /**
   * For Android, where Firebase gives your app a push that comes while it is open and shows nothing. This shows it, unless
   * the person has the chat open. A press on it opens the conversation by itself, once `configure` has run. False when the
   * push is not the chat's, and always on iOS, which shows pushes itself.
   */
  showPush: async (data: FellixPushData, title?: string | null, body?: string | null): Promise<boolean> =>
    data?.fellix === 'chat' && call(() => Native.showPush(data, title ?? null, body ?? null)),

  /** Opens the conversation of the push the person pressed. False, and nothing happens, when the push is not the chat's. */
  handlePush: async (data: FellixPushData): Promise<boolean> => {
    if (data?.fellix !== 'chat') return false
    const id = Number(data.conversation_id)
    await (Number.isSafeInteger(id) && id > 0 ? FellixChat.presentConversation(id) : FellixChat.present())
    return true
  },

  /** Shows or hides a round chat button above every screen. Hidden until this asks for it. */
  setLauncherVisible: (visible: boolean) => call(() => Native.setLauncherVisible(visible)),

  /** Lifts the launcher off the bottom, for a tab bar. */
  setLauncherBottomPadding: (padding: number) => call(() => Native.setLauncherBottomPadding(padding)),

  /** Replies the person has not seen. It is live while the app runs and the chat is loaded. */
  getUnreadCount: () => call(() => Native.unreadCount()),

  onUnreadCountChange: (listener: (count: number) => void): FellixSubscription =>
    Native.onUnreadCountChange(({ count }) => listener(count)),

  /** While a listener stands here, a link in the chat comes to the app and does not open by itself. */
  onLink: (listener: (url: string) => void): FellixSubscription => {
    const subscription = Native.onLink(({ url }) => listener(url))
    linkHandlers.add(listener)
    if (linkHandlers.size === 1) void Native.setHandlesLinks(true)
    return {
      remove: () => {
        subscription.remove()
        if (linkHandlers.delete(listener) && linkHandlers.size === 0) void Native.setHandlesLinks(false)
      },
    }
  },
}

export default FellixChat
