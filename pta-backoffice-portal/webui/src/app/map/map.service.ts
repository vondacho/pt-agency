import { httpResource } from '@angular/common/http';
import { Injectable, InjectionToken } from '@angular/core';
import type * as Leaflet from 'leaflet';

/** What maps are drawn with (the server's settings); without tiles, there is no map. */
export interface MapSettings {
  tiles?: string;
  attribution?: string;
  /** addresses can be looked up */
  search?: boolean;
}

@Injectable({ providedIn: 'root' })
export class MapService {
  readonly settings = httpResource<MapSettings>(() => '/api/map', { defaultValue: {} });
}

/** Leaflet and its styles, fetched from the site itself the first time a map is shown. */
export const LEAFLET = new InjectionToken<() => Promise<typeof Leaflet>>('Leaflet', {
  providedIn: 'root',
  factory: () => async () => {
    const [module] = await Promise.all([import('leaflet'), stylesheet()]);
    // a CommonJS module: whole in its default export
    return (module as { default?: typeof Leaflet }).default ?? module;
  },
});

/** The bundle "leaflet" of angular.json. */
let styles: Promise<void> | undefined;
function stylesheet(): Promise<void> {
  return styles ??= new Promise((resolve, reject) => {
    const link = Object.assign(document.createElement('link'), { rel: 'stylesheet', href: 'leaflet.css' });
    link.onload = () => resolve();
    link.onerror = () => {
      styles = undefined;
      link.remove();
      reject(new Error('leaflet.css'));
    };
    document.head.append(link);
  });
}
