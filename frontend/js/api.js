const API_CONFIGURATION_ERROR =
  'The backend API is not configured. For GitHub Pages, set API_BASE_URL in js/config.js to your deployed backend URL.';

const API = {
  BASE_URL: window.SYNAPSE_CONFIG?.API_BASE_URL || '',
  ollamaCompanionToken: null,

  request(path, options = {}) {
    if (!this.BASE_URL) {
      throw new Error(API_CONFIGURATION_ERROR);
    }
    const headers = new Headers(options.headers || {});
    const accessToken = Auth.getSession()?.access_token;
    if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`);
    return fetch(`${this.BASE_URL}${path}`, { ...options, headers });
  },

  async getOllamaStatus() {
    let pairingResponse;
    try {
      pairingResponse = await this.request('/api/ollama/pair', {
        method: 'POST',
        cache: 'no-store'
      });
    } catch (networkError) {
      throw new Error(`Cannot reach the local SYNAPSE companion at ${this.BASE_URL}.`);
    }

    const pairing = await pairingResponse.json().catch(() => null);
    if (!pairingResponse.ok || !pairing?.token) {
      throw new Error(pairing?.detail || 'Could not pair with the local Ollama companion.');
    }
    this.ollamaCompanionToken = pairing.token;

    let response;
    try {
      response = await this.request('/api/ollama/status', {
        cache: 'no-store',
        headers: { 'X-Synapse-Companion-Token': this.ollamaCompanionToken }
      });
    } catch (networkError) {
      throw new Error(`Cannot reach the local SYNAPSE companion at ${this.BASE_URL}.`);
    }

    const body = await response.json().catch(() => null);
    if (!response.ok) {
      throw new Error(body?.detail || `Local companion returned an error (${response.status}).`);
    }
    return body;
  },

  async runDebate(question, mode) {
    if (!this.BASE_URL) {
      throw new Error(API_CONFIGURATION_ERROR);
    }

    const session = Auth.getSession();
    const payload = {
      question: question,
      mode: mode,
      user_email: session ? (session.email || session.identifier) : null,
      recipient: session ? (session.email || session.identifier) : null
    };

    const headers = { 'Content-Type': 'application/json' };
    if (mode === 'ollama') {
      if (!this.ollamaCompanionToken) {
        throw new Error('Check the local Ollama connection before starting a local debate.');
      }
      headers['X-Synapse-Companion-Token'] = this.ollamaCompanionToken;
    }

    let res;
    try {
      res = await this.request('/api/debate/run', {
        method: 'POST',
        headers,
        body: JSON.stringify(payload)
      });
    } catch (networkError) {
      throw new Error(`Cannot reach backend server at ${this.BASE_URL}. Ensure uvicorn is running.`);
    }

    const contentType = res.headers.get('content-type') || '';
    if (!res.ok) {
      if (contentType.includes('application/json')) {
        const errJson = await res.json();
        throw new Error(errJson.detail || 'Debate processing failed.');
      } else {
        const textErr = await res.text();
        throw new Error(`Server returned error (${res.status}): ${textErr.substring(0, 150)}`);
      }
    }

    return await res.json();
  },

  async persistDebate(debateRecord) {
    const history = JSON.parse(localStorage.getItem('synapse_history') || '[]');
    history.unshift(debateRecord);
    localStorage.setItem('synapse_history', JSON.stringify(history));
  }
};