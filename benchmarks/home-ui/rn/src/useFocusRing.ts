import {useState} from 'react';
import {Animated} from 'react-native';
import {look} from './look';

/**
 * The focus ring and scale. JavaScript starts both when the focus event arrives; the UI thread
 * runs them, and the card does not render again.
 */
export const useFocusRing = (onFocused?: () => void, isFocusedAtStart = false) => {
  const [values] = useState(() => {
    const scale = new Animated.Value(isFocusedAtStart ? look.focusScale : 1, {useNativeDriver: true});
    const ring = new Animated.Value(isFocusedAtStart ? 1 : 0, {useNativeDriver: true});
    const scaleTo = (toValue: number) =>
      Animated.timing(scale, {toValue, duration: look.focusMs, useNativeDriver: true}).start();
    return {
      scaled: {transform: [{scale}]},
      ringed: {opacity: ring},
      focus: () => {
        ring.setValue(1);
        scaleTo(look.focusScale);
      },
      blur: () => {
        ring.setValue(0);
        scaleTo(1);
      },
    };
  });
  return {
    scaled: values.scaled,
    ringed: values.ringed,
    onFocus: () => {
      values.focus();
      onFocused?.();
    },
    onBlur: values.blur,
  };
};
