import React, {memo} from 'react';
import {FlatList, StyleSheet, View} from 'react-native';
import {Card} from './Card';
import {columns, look, rowIndexes} from './look';
import {pinned as pinnedItem, PosterRow} from './PosterRow';

// FlatList's types miss the TV value 'item' that its ScrollView accepts.
const pinned = {...pinnedItem, snapToAlignment: pinnedItem.snapToAlignment as unknown as 'start'};

/**
 * Rows are created after the start and then stay, so that a held key always finds the next one.
 * With a window of 7, held Up jumped over rows that were not created again in time.
 */
const ROW_WINDOW = 25;

const keyOf = (item: number) => String(item);
const cardLayout = (_: unknown, index: number) => ({
  length: look.cardPitch,
  offset: look.rowStart + look.cardPitch * index,
  index,
});
const rowLayout = (_: unknown, index: number) => ({
  length: look.rowHeight,
  offset: look.rowHeight * index,
  index,
});

const Cards = memo(({row}: {row: number}) => (
  <PosterRow row={row}>
    <FlatList
      {...pinned}
      horizontal
      data={columns}
      keyExtractor={keyOf}
      getItemLayout={cardLayout}
      initialNumToRender={6}
      maxToRenderPerBatch={6}
      updateCellsBatchingPeriod={16}
      windowSize={5}
      removeClippedSubviews={false}
      contentContainerStyle={styles.cards}
      renderItem={({item}) => (
        <View style={styles.cell}>
          <Card row={row} column={item} />
        </View>
      )}
    />
  </PosterRow>
));

export const Rows = () => (
  <FlatList
    {...pinned}
    data={rowIndexes}
    keyExtractor={keyOf}
    getItemLayout={rowLayout}
    initialNumToRender={2}
    maxToRenderPerBatch={2}
    updateCellsBatchingPeriod={16}
    windowSize={ROW_WINDOW}
    removeClippedSubviews={false}
    contentContainerStyle={styles.rows}
    renderItem={({item}) => <Cards row={item} />}
  />
);

const styles = StyleSheet.create({
  cell: {width: look.cardPitch},
  cards: {paddingLeft: look.rowStart, paddingTop: look.rowTop, paddingRight: look.rowEnd - look.cardGap},
  rows: {paddingBottom: look.rowsEnd},
});
