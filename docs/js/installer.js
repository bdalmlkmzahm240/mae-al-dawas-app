(() => {
  const DEFAULT_APK_URL =
    'https://github.com/bdalmlkmzahm240/mae-al-dawas-app/releases/download/v1.0.0/MaeAlDawas-v1.0.apk';
  const LATEST_RELEASE_API =
    'https://api.github.com/repos/bdalmlkmzahm240/mae-al-dawas-app/releases/latest';

  const apkBtn = document.getElementById('apk-download-btn');
  const pwaBtn = document.getElementById('pwa-install-btn');
  const pwaStatusBox = document.getElementById('pwa-status-box');
  const copyLinkBtn = document.getElementById('copy-link-btn');
  const shareLinkBtn = document.getElementById('share-link-btn');
  const shareFeedback = document.getElementById('share-feedback');
  const versionBadge = document.getElementById('version-badge');
  const sizeBadge = document.getElementById('size-badge');

  let deferredPrompt = null;

  function showBox(box, text, tone) {
    if (!box) return;
    box.textContent = text;
    box.className = `notice-box ${tone || ''}`.trim();
  }

  // Register Service Worker so the site is immediately installable as a PWA
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('./sw.js', { scope: './' }).catch(() => {});
  }

  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault();
    deferredPrompt = e;
    if (pwaBtn) {
      pwaBtn.disabled = false;
    }
  });

  window.addEventListener('appinstalled', () => {
    deferredPrompt = null;
    showBox(
      pwaStatusBox,
      'تم تثبيت نسخة الويب (مياه الدواس) على جهازك بنجاح! يمكنك فتحها من الشاشة الرئيسية.',
      'success'
    );
  });

  if (pwaBtn) {
    pwaBtn.addEventListener('click', async () => {
      if (deferredPrompt) {
        deferredPrompt.prompt();
        const choice = await deferredPrompt.userChoice;
        if (choice && choice.outcome === 'accepted') {
          showBox(pwaStatusBox, 'جاري تثبيت التطبيق على الشاشة الرئيسية...', 'success');
        } else {
          showBox(pwaStatusBox, 'تم إلغاء التثبيت. يمكنك التثبيت في أي وقت من نفس الزر.', 'warning');
        }
        deferredPrompt = null;
        return;
      }

      const ua = navigator.userAgent || '';
      const isStandalone =
        window.matchMedia('(display-mode: standalone)').matches ||
        window.navigator.standalone === true;

      if (isStandalone) {
        showBox(pwaStatusBox, 'أنت تستخدم نسخة التطبيق المثبّتة بالفعل.', 'success');
        window.location.href = './app.html';
        return;
      }

      if (/iPhone|iPad|iPod/i.test(ua)) {
        showBox(
          pwaStatusBox,
          'على الآيفون (Safari): اضغط على أيقونة المشاركة في الأسفل ثم اختر «إضافة إلى الشاشة الرئيسية» (Add to Home Screen).',
          'warning'
        );
      } else {
        showBox(
          pwaStatusBox,
          'من قائمة المتصفح (⋮) في الأعلى اختر «تثبيت التطبيق» أو «إضافة إلى الشاشة الرئيسية»، أو افتح نظام الويب مباشرة من الزر بالأسفل.',
          'warning'
        );
      }
    });
  }

  if (copyLinkBtn) {
    copyLinkBtn.addEventListener('click', async () => {
      const url = window.location.href.split('#')[0];
      try {
        await navigator.clipboard.writeText(url);
        showBox(shareFeedback, 'تم نسخ رابط التثبيت بنجاح.', 'success');
      } catch (_) {
        showBox(shareFeedback, `الرابط: ${url}`, '');
      }
    });
  }

  if (shareLinkBtn) {
    shareLinkBtn.addEventListener('click', async () => {
      const url = window.location.href.split('#')[0];
      if (navigator.share) {
        try {
          await navigator.share({
            title: 'تطبيق مياه الدواس',
            text: 'ثبّت تطبيق مياه الدواس للأندرويد أو افتح نسخة الويب مباشرة:',
            url
          });
        } catch (_) {}
      } else if (copyLinkBtn) {
        copyLinkBtn.click();
      }
    });
  }

  // Optionally update APK link from latest GitHub release if reachable
  fetch(LATEST_RELEASE_API, { headers: { Accept: 'application/vnd.github+json' } })
    .then((res) => (res.ok ? res.json() : null))
    .then((release) => {
      if (!release || !Array.isArray(release.assets)) return;
      const apkAsset = release.assets.find(
        (asset) =>
          typeof asset.name === 'string' &&
          asset.name.toLowerCase().endsWith('.apk') &&
          typeof asset.browser_download_url === 'string' &&
          asset.browser_download_url.startsWith('https://github.com/')
      );

      if (release.tag_name && versionBadge) {
        versionBadge.textContent = `الإصدار: ${release.tag_name}`;
      }

      if (apkAsset && apkBtn) {
        apkBtn.href = apkAsset.browser_download_url;
        apkBtn.setAttribute('download', apkAsset.name);
        if (typeof apkAsset.size === 'number' && sizeBadge) {
          const mb = (apkAsset.size / (1024 * 1024)).toFixed(1);
          sizeBadge.textContent = `حجم APK: ${mb} MB`;
        }
      } else if (apkBtn) {
        apkBtn.href = DEFAULT_APK_URL;
      }
    })
    .catch(() => {});
})();
