import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';

// The icon font is large (~4 MB, cached by the service worker after the first visit). Until it
// has loaded, icon ligature names ("add_location_alt") would show as text; styles.scss keeps
// them invisible until <html> gets .icons-ready.
document.fonts
  ?.load('24px "Material Symbols Outlined"', 'home')
  .then(() => document.documentElement.classList.add('icons-ready'))
  .catch(() => document.documentElement.classList.add('icons-ready'));

bootstrapApplication(App, appConfig)
  .catch((err) => console.error(err));
