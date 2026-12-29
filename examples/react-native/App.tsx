import React, { useEffect, useState } from 'react'
import { Appearance, Button, PermissionsAndroid, Platform, ScrollView, StyleSheet, Text, View } from 'react-native'
import { FellixChat } from '@fellixai/react-native'
import Intercom from '@fellixai/react-native/intercom'
import { CONVERSATION, HOST, JWT, KEY } from './settings'

const ready = FellixChat.configure(KEY, HOST ? { host: HOST } : {})

ready.then(() => FellixChat.setUserJwtProvider(async () => JWT || null)).catch(() => {})

/** The same person, with a signature the server refuses, as it refuses a token that ran out. */
const refused = (jwt: string) => jwt.replace(/[^.]+$/, (signature) => [...signature].reverse().join(''))

export default function App() {
  const [unread, setUnread] = useState(0)
  const [launcher, setLauncher] = useState(false)
  const [dark, setDark] = useState(false)
  const [said, setSaid] = useState('Starting')

  useEffect(() => {
    const subscription = FellixChat.onUnreadCountChange(setUnread)
    ready.then(() => setSaid('Ready')).catch((error) => setSaid(error.code))
    return () => subscription.remove()
  }, [])

  const run = (title: string, work: () => Promise<unknown>) => (
    <View style={styles.row}>
      <Button title={title} onPress={() => work().then(() => setSaid(`${title}: done`)).catch((error) => setSaid(`${title}: ${error.code}`))} />
    </View>
  )

  return (
    <ScrollView contentContainerStyle={styles.page}>
      <Text>{said}</Text>
      <Text>Unread: {unread}</Text>
      {run('Chat', () => FellixChat.present())}
      {run('Help centre', () => FellixChat.presentHelpCenter())}
      {run('Book', () => FellixChat.presentBooking())}
      {run('Write a message', () => FellixChat.presentComposer('My card does not scan'))}
      {run('Press a chat button', () => FellixChat.presentChatButton('talk-to-us'))}
      {run('Wrong id', () => FellixChat.presentArticle('abc'))}
      {run('Give a push token', () => FellixChat.setPushToken('example-token-react-native'))}
      {Platform.OS === 'android' && run('Allow pushes', () => PermissionsAndroid.request('android.permission.POST_NOTIFICATIONS'))}
      {Platform.OS === 'android' && run('Take a push', async () => {
        const data = { fellix: 'chat', conversation_id: CONVERSATION, unread_count: '1' }
        if (!(await FellixChat.showPush(data, 'Acme', 'A reply waits for you'))) throw Object.assign(new Error(), { code: 'not shown' })
      })}
      {run('Press a push', async () => {
        const ours = await FellixChat.handlePush({ fellix: 'chat', conversation_id: CONVERSATION })
        const other = await FellixChat.handlePush({ title: 'Of the app itself' })
        if (!ours || other) throw Object.assign(new Error(), { code: `ours ${ours}, other ${other}` })
      })}
      {run('Sign in', () => FellixChat.login(JWT))}
      {run('Sign in with a refused token', () => FellixChat.login(refused(JWT)))}
      {run('Sign out', () => FellixChat.logout())}
      {run('Send attributes', () => FellixChat.setAttributes({ plan: 'pro', seats: 3, trial: false }))}
      {run('Intercom compose', () => Intercom.presentMessageComposer('From the old name'))}
      {run('Dark look', async () => {
        setDark(!dark)
        Appearance.setColorScheme(dark ? 'unspecified' : 'dark')
      })}
      {run('Launcher', () => {
        setLauncher(!launcher)
        return FellixChat.setLauncherVisible(!launcher)
      })}
    </ScrollView>
  )
}

const styles = StyleSheet.create({
  page: { paddingTop: 72, paddingBottom: 96, paddingHorizontal: 16, backgroundColor: 'white' },
  row: { marginTop: 8 },
})
