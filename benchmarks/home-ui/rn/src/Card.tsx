import React, {memo} from 'react';
import {Animated, Image, Pressable, StyleSheet, Text, View} from 'react-native';
import {look, posters, titleAt, titles} from './look';
import {show} from './shown';
import {useFocusRing} from './useFocusRing';

type Props = {row: number; column: number};

export const Card = memo(({row, column}: Props) => {
  const title = titleAt(row, column);
  const {scaled, ringed, onFocus, onBlur} = useFocusRing(
    () => show(title),
    row === 0 && column === 0,
  );
  return (
    <Pressable
      testID={`card-${row}-${column}`}
      scrollSnapOffset={look.rowStart}
      hasTVPreferredFocus={row === 0 && column === 0}
      onFocus={onFocus}
      onBlur={onBlur}
      style={styles.card}>
      <Animated.View style={[styles.card, scaled]}>
        <View style={styles.frame}>
          <Image source={posters[title]} fadeDuration={0} style={styles.poster} />
          <Animated.View testID="ring" style={[styles.ring, ringed]} />
        </View>
        <Text numberOfLines={1} style={styles.title}>
          {titles[title].title}
        </Text>
        <Text numberOfLines={1} style={styles.subtitle}>
          {titles[title].subtitle}
        </Text>
      </Animated.View>
    </Pressable>
  );
});

const styles = StyleSheet.create({
  card: {width: look.cardWidth, height: look.cardHeight},
  frame: {width: look.cardWidth, height: look.frameHeight, padding: look.ringWidth},
  poster: {width: look.posterWidth, height: look.posterHeight, backgroundColor: look.placeholder},
  ring: {...StyleSheet.absoluteFill, borderWidth: look.ringWidth, borderColor: look.ring},
  title: {
    marginTop: 4,
    height: 18,
    fontFamily: 'Outfit',
    fontWeight: '500',
    fontSize: 14,
    color: look.text,
    includeFontPadding: false,
  },
  subtitle: {height: 16, fontFamily: 'Outfit', fontSize: 12, color: look.muted, includeFontPadding: false},
});
