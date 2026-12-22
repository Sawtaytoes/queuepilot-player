import React, {memo} from 'react';
import {Animated, Pressable, StyleSheet, Text, View} from 'react-native';
import {look, rail} from './look';
import {useFocusRing} from './useFocusRing';

const Item = memo(({index}: {index: number}) => {
  const {scaled, ringed, onFocus, onBlur} = useFocusRing();
  return (
    <Pressable testID={`rail-${index}`} onFocus={onFocus} onBlur={onBlur} style={styles.item}>
      <Animated.View style={[styles.face, scaled]}>
        <Text style={styles.label}>{rail[index]}</Text>
        <Animated.View testID="ring" style={[styles.ring, ringed]} />
      </Animated.View>
    </Pressable>
  );
});

export const Rail = memo(() => (
  <View style={styles.rail}>
    {rail.map((name, index) => (
      <Item key={name} index={index} />
    ))}
  </View>
));

const styles = StyleSheet.create({
  rail: {position: 'absolute', left: 8, top: 100, width: look.railWidth - 16},
  item: {height: look.railItem},
  face: {height: look.railItem, alignItems: 'center', justifyContent: 'center'},
  label: {fontFamily: 'Outfit', fontWeight: '500', fontSize: 14, color: look.muted, includeFontPadding: false},
  ring: {...StyleSheet.absoluteFill, borderWidth: look.ringWidth, borderColor: look.ring},
});
