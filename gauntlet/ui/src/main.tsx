import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.tsx';
// Bundled fonts (no network needed): Inter for reading, Archivo for titles and scores.
import '@fontsource-variable/inter/wght.css';
import '@fontsource-variable/archivo/wdth.css';
import './styles/tokens.css';
import './styles/base.css';
import './styles/components.css';
import './styles/charts.css';
import './styles/pages.css';
import './styles/present.css';
import './styles/clarity.css';
import './styles/system.css';

const root = document.getElementById('root');
if (root) {
  createRoot(root).render(
    <StrictMode>
      <App />
    </StrictMode>,
  );
}
