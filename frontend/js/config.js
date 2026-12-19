const API_BASE_URL = 'https://synapse-ql9r.onrender.com';

(() => {
  const configuredUrl =
    API_BASE_URL ||
    window.SYNAPSE_API_BASE_URL ||
    window.SYNAPSE_CONFIG?.API_BASE_URL ||
    '';
  const isGitHubPages = window.location.hostname.toLowerCase().endsWith('.github.io');

  window.SYNAPSE_CONFIG = Object.freeze({
    ...window.SYNAPSE_CONFIG,
    API_BASE_URL: (configuredUrl || (isGitHubPages ? '' : window.location.origin)).replace(/\/+$/, '')
  });
})();
