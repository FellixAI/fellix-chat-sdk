/**
 * Puts the iOS and Android packages of this repository inside the npm package, so an app needs no second registry and
 * the three can never disagree. `--check` fails when the copies are not what the sources say.
 */
const fs = require('fs')
const path = require('path')

const root = path.resolve(__dirname, '..', '..')
const here = path.resolve(__dirname, '..')
const COPIES = [
  ['LICENSE', 'LICENSE'],
  ['README.md', 'README.md'],
  ['ios/Sources/FellixChat', 'ios/core'],
  ['android/chat/src/main', 'android/core'],
  ['android/chat/consumer-rules.pro', 'android/consumer-rules.pro'],
]

const files = (at) => {
  if (!fs.existsSync(at)) return []
  if (fs.statSync(at).isFile()) return ['']
  return fs.readdirSync(at, { recursive: true }).filter((name) => fs.statSync(path.join(at, name)).isFile() && !name.endsWith('.DS_Store')).sort()
}

const version = JSON.parse(fs.readFileSync(path.join(here, 'package.json'), 'utf8')).version
const problems = []

for (const [file, pattern] of [
  ['android/gradle.properties', /^fellix\.version=(.+)$/m],
  ['ios/Sources/FellixChat/ChatPage.swift', /static let version = "([^"]+)"/],
  ['README.md', /"ai\.fellix:chat:([^"]+)"/],
  ['react-native/package-lock.json', /"version": "([^"]+)"/],
]) {
  const found = pattern.exec(fs.readFileSync(path.join(root, file), 'utf8'))?.[1]
  if (found !== version) problems.push(`${file} says ${found}, package.json says ${version}`)
}

for (const [from, to] of COPIES) {
  const source = path.join(root, from)
  const target = path.join(here, to)
  if (process.argv.includes('--check')) {
    const missing = !fs.existsSync(target)
    const same =
      !missing &&
      files(source).join() === files(target).join() &&
      files(source).every((name) => fs.readFileSync(path.join(source, name)).equals(fs.readFileSync(path.join(target, name))))
    if (!same) problems.push(`${to} is not ${from}: run npm run vendor`)
  } else if (problems.length === 0) {
    fs.rmSync(target, { recursive: true, force: true })
    fs.cpSync(source, target, { recursive: true })
  }
}

if (problems.length > 0) {
  console.error(problems.join('\n'))
  process.exit(1)
}
