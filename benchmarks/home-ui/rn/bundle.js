/**
 * Gradle calls this as React Native's command-line tool: `bundle.js bundle --name value ...`. It
 * hands the options to the bundle command of React Native's own Metro plugin.
 */
const path = require('node:path');
const {bundleCommand} = require('@react-native/community-cli-plugin');

const camelCase = name => name.replace(/-(.)/g, (_, letter) => letter.toUpperCase());
const given = process.argv.slice(3);
const values = {};
for (const {name, default: standard, parse = value => value} of bundleCommand.options) {
  const flag = name.split(' ')[0];
  const at = given.indexOf(flag);
  const next = given[at + 1];
  const isGiven = at >= 0;
  const value = isGiven && next !== undefined && !next.startsWith('--') ? parse(next) : isGiven;
  values[camelCase(flag.slice(2))] = isGiven ? value : standard;
}

const context = {
  root: __dirname,
  reactNativePath: path.join(__dirname, 'node_modules/react-native'),
  platforms: {android: {}},
};
bundleCommand.func([], context, values).catch(error => {
  console.error(error);
  process.exit(1);
});
