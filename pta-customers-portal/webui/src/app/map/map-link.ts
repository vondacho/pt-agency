import type { Position } from './venue-map';

/** A page with the venue's map: the business's own link, else OpenStreetMap's at its position. */
export function mapLink(venue: { mapUrl?: string | null; position?: Position | null }): string | null {
  if (venue.mapUrl) return venue.mapUrl;
  const at = venue.position;
  return at ? `https://www.openstreetmap.org/?mlat=${at.latitude}&mlon=${at.longitude}#map=17/${at.latitude}/${at.longitude}` : null;
}
