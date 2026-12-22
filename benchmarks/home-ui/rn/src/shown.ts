import {useSyncExternalStore} from 'react';

/** The focused title, outside React, so that only the hero renders when it changes. */
let shown = 0;
const listeners = new Set<() => void>();

export const show = (title: number) => {
  if (title === shown) return;
  shown = title;
  listeners.forEach(listener => listener());
};

const subscribe = (listener: () => void) => {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
};

export const useShown = () => useSyncExternalStore(subscribe, () => shown);
