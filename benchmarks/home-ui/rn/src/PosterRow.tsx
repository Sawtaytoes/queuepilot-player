import React, {memo, ReactNode} from 'react';
import {StyleSheet, Text, TVFocusGuideView, View} from 'react-native';
import {look, rows} from './look';

/**
 * One row's label and its list. The row rests at the top of the page when a card in it has focus.
 * Focus stays in the rows at their top and right ends, and at a held key it waits for the next
 * card to exist rather than jump to another row.
 */
export const PosterRow = memo(({row, children}: {row: number; children: ReactNode}) => (
  <View scrollSnapOffset={0} style={styles.row}>
    <Text style={styles.label}>{rows[row]}</Text>
    <TVFocusGuideView trapFocusRight trapFocusUp={row === 0} style={styles.cards}>
      {children}
    </TVFocusGuideView>
  </View>
));

/** Focus scrolling runs in the native scroll view, as in the other two apps. */
export const pinned = {
  snapToAlignment: 'item',
  scrollAnimationDuration: look.scrollMs,
  scrollAnimationEasing: 'ease-out',
  showsHorizontalScrollIndicator: false,
  showsVerticalScrollIndicator: false,
} as const;

const styles = StyleSheet.create({
  row: {height: look.rowHeight},
  label: {
    height: look.rowLabel,
    paddingLeft: look.rowStart,
    fontFamily: 'Outfit',
    fontWeight: '500',
    fontSize: 18,
    color: look.text,
    includeFontPadding: false,
  },
  cards: {height: look.rowHeight - look.rowLabel},
});
