import React, {memo, useState} from 'react';
import {Image, StyleSheet, Text, View} from 'react-native';
import {backdrops, look, titles} from './look';
import {useShown} from './shown';

/** The old backdrop stays under the new one until the new one is ready. */
const Backdrop = memo(({title}: {title: number}) => {
  const [ready, setReady] = useState(title);
  return (
    <View style={styles.backdrop}>
      <Image source={backdrops[ready]} fadeDuration={0} style={styles.picture} />
      {backdrops[title].uri !== backdrops[ready].uri && (
        <Image
          source={backdrops[title]}
          fadeDuration={0}
          onLoad={() => setReady(title)}
          style={styles.picture}
        />
      )}
      <View style={styles.scrims} />
    </View>
  );
});

export const Hero = memo(() => {
  const title = useShown();
  return (
    <View style={styles.hero}>
      <Backdrop title={title} />
      <Text numberOfLines={1} style={styles.title}>
        {titles[title].title}
      </Text>
      <Text numberOfLines={1} style={styles.meta}>
        {titles[title].meta}
      </Text>
    </View>
  );
});

const left = look.railWidth + look.rowStart;

const styles = StyleSheet.create({
  hero: StyleSheet.absoluteFill,
  backdrop: {position: 'absolute', top: 0, right: 0, width: look.backdropWidth, height: look.backdropHeight},
  picture: {position: 'absolute', width: look.backdropWidth, height: look.backdropHeight},
  scrims: {
    ...StyleSheet.absoluteFill,
    backgroundImage: `linear-gradient(to right, ${look.background}, ${look.clear}), linear-gradient(to top, ${look.background}, ${look.clear})`,
  },
  title: {
    position: 'absolute',
    left,
    top: 64,
    width: 560,
    height: 44,
    fontFamily: 'Outfit',
    fontWeight: '500',
    fontSize: 34,
    color: look.text,
    includeFontPadding: false,
  },
  meta: {
    position: 'absolute',
    left,
    top: 116,
    width: 560,
    height: 22,
    fontFamily: 'Outfit',
    fontSize: 15,
    color: look.muted,
    includeFontPadding: false,
  },
});
