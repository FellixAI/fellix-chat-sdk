const path = require('path')
const { getDefaultConfig, mergeConfig } = require('@react-native/metro-config')

const library = path.resolve(__dirname, '../../react-native')
const own = (name) => path.join(__dirname, 'node_modules', name)

/** The library is read from this repository; React comes from this app only, never twice. */
module.exports = mergeConfig(getDefaultConfig(__dirname), {
  watchFolders: [library],
  resolver: {
    nodeModulesPaths: [path.join(__dirname, 'node_modules')],
    extraNodeModules: { react: own('react'), 'react-native': own('react-native'), '@babel/runtime': own('@babel/runtime') },
    blockList: [new RegExp(`${library.replace(/[/\\]/g, '\\/')}\\/node_modules\\/(react|react-native)\\/.*`)],
  },
})
