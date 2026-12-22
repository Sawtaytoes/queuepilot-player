import React from 'react';
import {StyleSheet, View} from 'react-native';
import {Hero} from './Hero';
import {look} from './look';
import {Rail} from './Rail';
import {Rows} from './Rows';

export const HomeScreen = () => (
  <View style={styles.page}>
    <Hero />
    <View style={styles.rows}>
      <Rows />
    </View>
    <Rail />
  </View>
);

const styles = StyleSheet.create({
  page: {flex: 1, backgroundColor: look.background},
  rows: {position: 'absolute', left: look.railWidth, top: look.heroHeight, right: 0, bottom: 0},
});
