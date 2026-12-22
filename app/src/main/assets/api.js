// JavaScript API. Методы синхронные; результаты действий применяются после запуска.
const __PENDING = {};
const __out = {texts:{}, images:{}, values:{}, variables:{}, notifications:[], logs:[], openApp:'',
  storage: __input.storage, pending: null};
const __str = (v, name) => {
  if (typeof v !== 'string' || !v) throw new Error(name + ': нужна непустая строка');
  return v;
};
let __call = 0;
const HyperWidgets = {
  action: __input.action,
  config: __input.config,
  device: {
    getBattery: () => __input.device.battery,
    getModel: () => __input.device.model,
    getAndroidVersion: () => __input.device.android,
    getHyperOsVersion: () => __input.device.hyperos,
    getStorage: () => __input.device.storage,
    getRam: () => __input.device.ram,
    getTime: () => __input.device.time,
    getNetwork: () => __input.device.network
  },
  network: {
    // fetch(url, {method, headers, body, timeout, cache}) -> {ok, status, body, error, json()}
    fetch: (url, options = {}) => {
      const key = String(__call++);
      const r = __responses[key];
      if (!r) {
        __out.pending = {key, url: __str(url, 'fetch'), options};
        throw __PENDING;
      }
      return Object.assign({json: () => JSON.parse(r.body)}, r);
    }
  },
  widget: {
    setText: (id, text) => { __out.texts[__str(id, 'setText')] = String(text); },
    setImage: (id, url) => { __out.images[__str(id, 'setImage')] = __str(url, 'setImage'); },
    setProgress: (id, value) => { __out.values[__str(id, 'setProgress')] = String(Number(value)); },
    setVariable: (name, value) => { __out.variables[__str(name, 'setVariable')] = String(value); },
    openApp: (pkg) => { __out.openApp = __str(pkg, 'openApp'); }
  },
  storage: {
    get: (key) => __out.storage[__str(key, 'get')] ?? null,
    set: (key, value) => { __out.storage[__str(key, 'set')] = value; }
  },
  notification: {
    show: (title, text) => { __out.notifications.push({title: __str(title, 'show'), text: String(text ?? '')}); }
  }
};
const console = {log: (...a) => { __out.logs.push(a.join(' ')); }};
const __finish = () => JSON.stringify(__out);
