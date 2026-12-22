import catalog from '../../shared/catalog.json';

/** The same measurements as shared/java/.../Look.java, in dp. */
export const look = {
  background: '#0B0F16',
  clear: 'rgba(11, 15, 22, 0)',
  ring: '#A3CF68',
  text: '#F2F4F7',
  muted: '#9AA4B2',
  placeholder: '#1B2330',
  railWidth: 96,
  railItem: 40,
  heroHeight: 210,
  backdropWidth: 640,
  backdropHeight: 360,
  rowHeight: 320,
  rowLabel: 28,
  rowTop: 10,
  rowStart: 24,
  posterWidth: 150,
  posterHeight: 225,
  ringWidth: 3,
  cardWidth: 156,
  frameHeight: 231,
  cardGap: 10,
  cardPitch: 166,
  cardHeight: 269,
  focusMs: 150,
  scrollMs: 250,
  focusScale: 1.06,
  rowEnd: 684,
  rowsEnd: 10,
};

export const rail = catalog.rail;
export const rows = catalog.rows;
export const titles = catalog.titles;
export const columns = Array.from({length: 30}, (_, column) => column);
export const rowIndexes = rows.map((_, row) => row);

export const titleAt = (row: number, column: number) => (row * 7 + column) % 60;

const twoDigits = (value: number) => String(value).padStart(2, '0');

/** One source object for each picture, so that a card that is reused compares equal. */
export const posters = titles.map((_, title) => ({
  uri: `asset:/posters/p${twoDigits(title)}.jpg`,
  width: look.posterWidth,
  height: look.posterHeight,
}));
export const backdrops = titles.map((_, title) => ({
  uri: `asset:/backdrops/b${twoDigits(title % 20)}.jpg`,
  width: look.backdropWidth,
  height: look.backdropHeight,
}));
