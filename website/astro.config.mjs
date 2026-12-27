import { defineConfig } from 'astro/config';

export default defineConfig({
  site: 'https://nc.mewx.org',
  output: 'static',
  trailingSlash: 'ignore',
  build: {
    format: 'directory',
  },
});
