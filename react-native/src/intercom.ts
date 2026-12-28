/**
 * The names an app that used `@intercom/intercom-react-native` already calls, answered by Fellix. Change the import and
 * the server's signing secret; the calls stay. A call with no counterpart in Fellix resolves to false and says so once
 * while the app is in development. `docs/moving-from-intercom.md` lists each one.
 */
import { FellixChat, FellixChatError, type FellixAttributes, type FellixSubscription } from './index'

export enum Visibility {
  GONE = 'GONE',
  VISIBLE = 'VISIBLE',
}

export enum LogLevel {
  ASSERT = 'ASSERT',
  DEBUG = 'DEBUG',
  DISABLED = 'DISABLED',
  ERROR = 'ERROR',
  INFO = 'INFO',
  VERBOSE = 'VERBOSE',
  WARN = 'WARN',
}

export enum ThemeMode {
  LIGHT = 'LIGHT',
  DARK = 'DARK',
  SYSTEM = 'SYSTEM',
}

export enum Space {
  home = 'HOME',
  helpCenter = 'HELP_CENTER',
  messages = 'MESSAGES',
  tickets = 'TICKETS',
}

export enum ContentType {
  Article = 'ARTICLE',
  Carousel = 'CAROUSEL',
  Survey = 'SURVEY',
  HelpCenterCollections = 'HELP_CENTER_COLLECTIONS',
  Conversation = 'CONVERSATION',
}

export enum ProactiveContentType {
  Carousel = 'CAROUSEL',
  Survey = 'SURVEY',
}

export const IntercomEvents = {
  IntercomUnreadCountDidChange: 'IntercomUnreadCountDidChange',
  IntercomWindowDidHide: 'IntercomWindowDidHide',
  IntercomWindowDidShow: 'IntercomWindowDidShow',
  IntercomHelpCenterWindowDidShow: 'IntercomHelpCenterWindowDidShow',
  IntercomHelpCenterWindowDidHide: 'IntercomHelpCenterWindowDidHide',
} as const

export interface Content {
  type: ContentType
  id?: string
  ids?: string[]
}

export const IntercomContent = {
  articleWithArticleId: (id: string): Content => ({ type: ContentType.Article, id }),
  carouselWithCarouselId: (id: string): Content => ({ type: ContentType.Carousel, id }),
  surveyWithSurveyId: (id: string): Content => ({ type: ContentType.Survey, id }),
  helpCenterCollectionsWithIds: (ids: string[]): Content => ({ type: ContentType.HelpCenterCollections, ids }),
  conversationWithConversationId: (id: string): Content => ({ type: ContentType.Conversation, id }),
}

export interface UserAttributes {
  userId?: string
  email?: string
  name?: string
  phone?: string
  languageOverride?: string
  signedUpAt?: number
  unsubscribedFromEmails?: boolean
  companies?: unknown[]
  customAttributes?: Record<string, unknown>
}

const said = new Set<string>()

function missing(name: string, why: string): Promise<boolean> {
  if (typeof __DEV__ !== 'undefined' && __DEV__ && !said.has(name)) {
    said.add(name)
    console.warn(`[fellix] Intercom.${name} does nothing here: ${why}`)
  }
  return Promise.resolve(false)
}

const done = async (work: Promise<unknown>) => {
  await work
  return true
}

function attributesFrom(given: UserAttributes): FellixAttributes {
  const out: FellixAttributes = {}
  const put = (name: string, value: unknown) => {
    if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') out[name] = value
  }
  for (const [name, value] of Object.entries(given.customAttributes ?? {})) put(name, value)
  put('user_id', given.userId)
  put('email', given.email)
  put('name', given.name)
  put('phone', given.phone)
  put('signed_up_at', given.signedUpAt)
  return out
}

let jwt: string | null = null
let provider: (() => Promise<string | null>) | null = null
let known = false
/** Moves on with each sign-in and sign-out: one that waited for its token must not undo a later one. */
let turns = 0

async function identify(given: UserAttributes): Promise<boolean> {
  const turn = ++turns
  const token = (await provider?.()) ?? jwt
  if (turn !== turns) return false
  if (token) await FellixChat.login(token)
  else await missing('loginUserWithUserAttributes without setUserJwt', 'only a signed token names a person, so the chat stays anonymous.')
  if (turn !== turns) return false
  await FellixChat.setAttributes(attributesFrom(given))
  if (turn !== turns) return false
  if (given.languageOverride) await FellixChat.setLanguage(given.languageOverride)
  known = true
  return true
}

const Intercom = {
  /** Intercom took its keys in native code; here the second value is the Fellix channel key (`wc_pk_…`). */
  initialize: (_apiKey: string, channelKey: string) => done(FellixChat.configure(channelKey)),
  loginUnidentifiedUser: async () => {
    known = true
    return true
  },
  loginUserWithUserAttributes: identify,
  logout: async () => {
    turns += 1
    jwt = null
    known = false
    return done(FellixChat.logout())
  },
  isUserLoggedIn: async () => known,
  setUserJwt: async (token: string) => {
    jwt = token
    return known ? done(FellixChat.login(token)) : true
  },
  setUserJwtProvider: async (next: () => Promise<string | null>) => {
    provider = next
    return done(FellixChat.setUserJwtProvider(next))
  },
  removeUserJwtProvider: async () => {
    provider = null
    return done(FellixChat.setUserJwtProvider(null))
  },
  setUserHash: (_hash: string) => missing('setUserHash', 'Fellix names people with a signed token. Send one with setUserJwt.'),
  updateUser: async (given: UserAttributes) => {
    await FellixChat.setAttributes(attributesFrom(given))
    if (given.languageOverride) await FellixChat.setLanguage(given.languageOverride)
    return true
  },
  logEvent: (name: string, _metaData?: Record<string, unknown>) => done(FellixChat.track(name)),

  present: () => done(FellixChat.present()),
  presentSpace: (space: Space) => done(space === Space.helpCenter ? FellixChat.presentHelpCenter() : FellixChat.present()),
  presentMessageComposer: (initialMessage?: string) => done(FellixChat.presentComposer(initialMessage)),
  /** An article or a conversation by its Fellix id. An id that came from Intercom is another number. */
  presentContent: async (content: Content) => {
    switch (content.type) {
      case ContentType.Article:
        return done(FellixChat.presentArticle(content.id ?? ''))
      case ContentType.Conversation:
        return done(FellixChat.presentConversation(content.id ?? ''))
      case ContentType.HelpCenterCollections:
        return done(FellixChat.presentHelpCenter())
      default:
        return missing(`presentContent(${content.type})`, 'Fellix has no such content.')
    }
  },
  hideIntercom: () => done(FellixChat.dismiss()),

  getUnreadConversationCount: () => FellixChat.getUnreadCount(),
  /** Not a name of Intercom's: it stands in for `new NativeEventEmitter(NativeModules.IntercomEventEmitter)`. */
  addEventListener: (event: string, listener: (event: { count: number }) => void): FellixSubscription => {
    if (event !== IntercomEvents.IntercomUnreadCountDidChange) {
      void missing(`addEventListener(${event})`, 'only the unread count is told.')
      return { remove: () => {} }
    }
    return FellixChat.onUnreadCountChange((count) => listener({ count }))
  },
  bootstrapEventListeners: () => () => {},

  setLauncherVisibility: (visibility: `${Visibility}`) => done(FellixChat.setLauncherVisible(visibility === 'VISIBLE')),
  setBottomPadding: (padding: number) => done(FellixChat.setLauncherBottomPadding(padding)),
  setThemeMode: (mode: `${ThemeMode}`) => done(FellixChat.setAppearance(mode === 'LIGHT' ? 'light' : mode === 'DARK' ? 'dark' : 'system')),

  sendTokenToIntercom: (_token: string) => missing('sendTokenToIntercom', 'this version sends no push notifications.'),
  setInAppMessageVisibility: (_visibility: `${Visibility}`) => missing('setInAppMessageVisibility', 'Fellix shows nothing by itself in an app.'),
  suppressProactiveContent: (_types: ProactiveContentType[]) => missing('suppressProactiveContent', 'Fellix shows nothing by itself in an app.'),
  setMessengerStyleId: (_id: string | null) => missing('setMessengerStyleId', "the look comes from the channel's settings."),
  setLogLevel: (_level: `${LogLevel}`) => missing('setLogLevel', 'the SDK writes no log.'),
  setAuthTokens: (_tokens: Record<string, string>) => missing('setAuthTokens', 'Fellix takes no other tokens.'),
  setNeedsStatusBarAppearanceUpdate: async () => true,
}

export { FellixChatError }
export default Intercom
