'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.resolve(__dirname, '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');

function runScrollStyle({ native = true, stored = null, locale = 'en' } = {}) {
  const nodes = {
    'scroll-style-label': { textContent: '' },
    'scroll-style-value': { textContent: '' },
    'scroll-style-choice': { addEventListener(type, listener) { this.listener = listener; } }
  };
  const classes = new Set();
  const requests = [];
  const values = new Map();
  if (stored !== null) values.set('insfav-plus-scroll-style', String(stored));
  let choice = null;
  const events = [];
  const window = {
    Android: native ? { request(raw) { requests.push(JSON.parse(raw)); } } : undefined,
    InsfavI18n: { locale: () => locale, onChange: null },
    nativeEvent(event, data) { events.push([event, data]); },
    showChoice(button, title, options, selected, onSelect) {
      choice = { title, options, selected, onSelect };
    },
    localStorage: {
      getItem(key) { return values.has(key) ? values.get(key) : null; },
      setItem(key, value) { values.set(key, String(value)); }
    }
  };
  const document = {
    getElementById(id) { return nodes[id]; },
    documentElement: {
      classList: {
        toggle(name, enabled) {
          if (enabled) classes.add(name);
          else classes.delete(name);
        }
      }
    }
  };
  vm.runInNewContext(read('web/static/scroll-style.js'), { window, document });
  return { nodes, classes, requests, values, events, window, get choice() { return choice; } };
}

test('scrollbar style uses the existing thumb and draws the grip without extra DOM', () => {
  const source = read('web/index.html');
  const packaged = read('app/src/main/assets/index.html');
  const css = read('web/static/scroll-style.css');
  assert.equal(packaged, source, 'packaged HTML must exactly match the web source');
  assert.match(source, /id="scroll-style-settings"/);
  assert.match(source, /id="scroll-style-choice"/);
  assert.match(source, /href="scroll-style\.css"/);
  assert.match(source, /src="scroll-style\.js"/);
  assert.match(source, /id="scroll-thumb"[^>]*><span><\/span><\/div>/, "Plus keeps its existing inner scroll ball");
  assert.doesNotMatch(source, /id="scroll-grip"/);
  assert.match(css, /#scroll-thumb>span\{display:none\}/, "INSFAV style hides the Plus ball without changing shared scroll logic");
  assert.match(css, /#scroll-thumb:after\{[^}]*content:""/);
  assert.match(css, /#scroll-thumb\.dragging:after/);
  assert.match(css, /html\\.insfav-scroll-style #main-scroll\\.idle\\{opacity:1;pointer-events:auto\\}/,
    'INSFAV keeps the entire idle scrollbar visible');
  assert.match(css, /html\\.insfav-scroll-style #main-scroll\\.idle button\\{opacity:1;pointer-events:auto;transform:none\\}/,
    'INSFAV keeps idle arrow controls visible and interactive');
  assert.match(css, /html\\.insfav-scroll-style #main-scroll\\.idle #scroll-thumb\\{pointer-events:auto;transform:none\\}/,
    'INSFAV keeps the scroll thumb in its visible position');
  assert.doesNotMatch(css, /html\\.insfav-scroll-style #main-scroll\\.idle\\{opacity:0\\}/,
    'INSFAV must not fade out the whole scrollbar');
  assert.equal(read('app/src/main/assets/scroll-style.css'), css,
    'packaged scrollbar CSS must exactly match the web source');
  assert.equal(read('app/src/main/assets/scroll-style.js'), read('web/static/scroll-style.js'),
    'packaged scrollbar behavior must exactly match the web source');
});

test('native scrollbar choice defaults to Plus, persists INSFAV and restores bootstrap state', () => {
  const app = runScrollStyle();
  assert.equal(app.nodes['scroll-style-value'].textContent, 'Plus');
  assert.equal(app.classes.has('insfav-scroll-style'), false);
  app.nodes['scroll-style-choice'].listener();
  assert.equal(app.choice.selected, 0);
  assert.deepEqual(JSON.parse(JSON.stringify(app.choice.options)), [['Plus', 0], ['INSFAV', 1]]);
  app.choice.onSelect(1);
  assert.equal(app.nodes['scroll-style-value'].textContent, 'INSFAV');
  assert.equal(app.classes.has('insfav-scroll-style'), true);
  assert.deepEqual(app.requests, [{ command: 'scroll-style', style: 1 }]);
  app.window.nativeEvent('bootstrap', { scrollStyle: 1 });
  assert.equal(app.nodes['scroll-style-value'].textContent, 'INSFAV');
  app.window.nativeEvent('scroll-style', { style: 0 });
  assert.equal(app.nodes['scroll-style-value'].textContent, 'Plus');
  assert.equal(app.classes.has('insfav-scroll-style'), false);
});

test('browser preview restores and persists the selected scrollbar style', () => {
  const app = runScrollStyle({ native: false, stored: '1', locale: 'tr-TR' });
  assert.equal(app.nodes['scroll-style-label'].textContent, 'Kaydırma çubuğu');
  assert.equal(app.nodes['scroll-style-value'].textContent, 'INSFAV');
  assert.equal(app.classes.has('insfav-scroll-style'), true);
  app.nodes['scroll-style-choice'].listener();
  assert.equal(app.choice.title, 'Kaydırma çubuğu');
  app.choice.onSelect(0);
  assert.equal(app.values.get('insfav-plus-scroll-style'), '0');
  assert.equal(app.nodes['scroll-style-value'].textContent, 'Plus');
  assert.equal(app.classes.has('insfav-scroll-style'), false);
});
