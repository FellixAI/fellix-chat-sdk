type Listener = (event: never) => void

const listeners: Record<string, Set<Listener>> = { unread: new Set(), link: new Set(), jwt: new Set() }
const emitter = (name: string) => (listener: Listener) => {
  listeners[name]!.add(listener)
  return { remove: () => listeners[name]!.delete(listener) }
}

export const native = {
  configure: jest.fn(async () => {}),
  login: jest.fn(async () => {}),
  logout: jest.fn(async () => {}),
  setAttributes: jest.fn(async () => {}),
  track: jest.fn(async () => {}),
  setLanguage: jest.fn(async () => {}),
  setAppearance: jest.fn(async () => {}),
  present: jest.fn(async () => {}),
  dismiss: jest.fn(async () => {}),
  setLauncherVisible: jest.fn(async () => {}),
  setLauncherBottomPadding: jest.fn(async () => {}),
  unreadCount: jest.fn(async () => 4),
  setHandlesLinks: jest.fn(async () => {}),
  setProvidesUserJwt: jest.fn(async () => {}),
  answerUserJwt: jest.fn(async () => {}),
  setPushToken: jest.fn(async () => {}),
  showPush: jest.fn(async () => true),
  onUserJwtNeeded: emitter('jwt'),
  onUnreadCountChange: emitter('unread'),
  onLink: emitter('link'),
}

export const emit = (name: 'unread' | 'link' | 'jwt', event: unknown) => listeners[name]!.forEach((listener) => listener(event as never))
export const TurboModuleRegistry = { getEnforcing: () => native }
