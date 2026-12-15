export const breakpointColumns = {
  default: 4,
  1280: 3,
  1024: 2,
  640: 1,
};

export type CardVariant = 'tall' | 'standard' | 'compact';

export const getCardVariant = (index: number): CardVariant => {
  const patterns: CardVariant[] = ['tall', 'standard', 'compact', 'standard', 'tall', 'compact', 'standard'];
  return patterns[index % patterns.length];
};
