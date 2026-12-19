const Auth = {
  getSession() {
    const raw = localStorage.getItem('synapse_active_session');
    const session = raw ? JSON.parse(raw) : null;
    return session?.access_token ? session : null;
  },

  setSession(userData) {
    localStorage.setItem('synapse_active_session', JSON.stringify(userData));
    this.syncNavbar();
  },

  logout() {
    const session = this.getSession();
    if (session?.access_token) {
      API.request('/api/auth/logout', { method: 'POST' })
        .then(response => {
          if (!response.ok) console.warn(`Backend logout failed (${response.status}).`);
        })
        .catch(error => console.warn('Backend logout could not be reached.', error));
    }
    localStorage.removeItem('synapse_active_session');
    this.syncNavbar();
    alert('You have been logged out.');
    showPage('landing');
  },

  syncNavbar() {
    const session = this.getSession();
    const navBtn = document.getElementById('nav-auth-btn');
    const badge = document.getElementById('user-badge');

    if (session) {
      if (navBtn) {
        navBtn.textContent = 'Sign Out';
        navBtn.onclick = () => Auth.logout();
      }
      if (badge) {
        badge.style.display = 'flex';
        const parts = session.full_name ? session.full_name.trim().split(' ') : ['User'];
        badge.textContent = parts.length > 1 
          ? (parts[0][0] + parts[1][0]).toUpperCase() 
          : parts[0].substring(0, 2).toUpperCase();
      }
    } else {
      if (navBtn) {
        navBtn.textContent = 'Sign In';
        navBtn.onclick = () => showPage('login');
      }
      if (badge) badge.style.display = 'none';
    }
  }
};

let pendingTarget = '';

async function requestOTP() {
  const targetInput = document.getElementById('login-target');
  const target = targetInput ? targetInput.value.trim().toLowerCase() : '';
  if (!targetInput || !targetInput.checkValidity() || !target) {
    alert('Please enter a valid email address.');
    return;
  }

  try {
    const res = await API.request('/api/auth/request-otp', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ target })
    });
    const data = await res.json().catch(() => ({}));
    if (res.ok) {
      pendingTarget = target;
      document.getElementById('otp-step-1').style.display = 'none';
      document.getElementById('otp-step-2').style.display = 'block';
      document.getElementById('otp-sent-label').textContent = `Code sent to ${target}`;
    } else {
      alert(`Error: ${data.detail || 'Unable to send verification code.'}`);
    }
  } catch (err) {
    alert(`Failed to connect to backend: ${err.message}`);
  }
}

async function verifyOTP() {
  const codeInput = document.getElementById('login-otp-code');
  const nameInput = document.getElementById('login-name');
  const code = codeInput ? codeInput.value.trim() : '';
  const name = nameInput ? nameInput.value.trim() || 'User' : 'User';

  if (!code || code.length < 6) {
    alert('Please enter the 6-digit verification code.');
    return;
  }
  if (!pendingTarget) {
    alert('Please request a verification code first.');
    return;
  }

  try {
    const res = await API.request('/api/auth/verify-otp', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ target: pendingTarget, code, full_name: name })
    });
    const data = await res.json().catch(() => ({}));
    if (res.ok) {
      Auth.setSession({ ...data.user, access_token: data.access_token });
      alert(`Authenticated successfully as ${data.user.full_name}!`);
      showPage('debate');
    } else {
      alert(`Verification Failed: ${data.detail || 'Unable to verify code.'}`);
    }
  } catch (err) {
    alert(`Failed to verify OTP: ${err.message}`);
  }
}

async function handleRegister() {
  const nameInput = document.getElementById('reg-name');
  const emailInput = document.getElementById('reg-email');
  const passInput = document.getElementById('reg-password');

  const full_name = nameInput ? nameInput.value.trim() : '';
  const email = emailInput ? emailInput.value.trim().toLowerCase() : '';
  const password = passInput ? passInput.value.trim() : '';

  if (!full_name || !email || !password) {
    alert('Please fill in your name, email, and password.');
    return;
  }

  try {
    const res = await API.request('/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ full_name, email, password })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      alert(`Registration Failed: ${data.detail || 'Unable to create account.'}`);
      return;
    }
    Auth.setSession({ ...data.user, access_token: data.access_token });
  } catch (err) {
    alert(`Registration failed because the backend could not be reached: ${err.message}`);
    return;
  }

  alert(`Account successfully created! Welcome, ${full_name}.`);
  showPage('debate');
}

async function handleLogin() {
  const emailInput = document.getElementById('login-email');
  const passInput = document.getElementById('login-password');

  const email = emailInput ? emailInput.value.trim().toLowerCase() : '';
  const password = passInput ? passInput.value.trim() : '';

  if (!email || !password) {
    alert('Please enter both email and password.');
    return;
  }

  try {
    const res = await API.request('/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password })
    });
    const data = await res.json().catch(() => ({}));

    if (!res.ok) {
      alert(`Authentication Failed: ${data.detail || 'Unable to sign in.'}`);
      return;
    }
    Auth.setSession({ ...data.user, access_token: data.access_token });
    alert(`Welcome back, ${data.user.full_name}!`);
    showPage('debate');
  } catch (err) {
    alert(`Authentication failed because the backend could not be reached: ${err.message}`);
  }
}