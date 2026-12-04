// Remote Automation Engine v3 - Real Touch/Mouse Event Dispatch for React UI
window.PR_REMOTE_ENGINE = {
  // React-এর বাটন ও কার্ডে আসল টাচ/ক্লিক ইভেন্ট পাঠানোর ফাংশন
  realClick: function (el) {
    if (!el) return;
    try {
      el.scrollIntoView({ block: 'center', behavior: 'instant' });
    } catch (e) {}
    const rect = el.getBoundingClientRect();
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + rect.height / 2;
    const opts = {
      bubbles: true,
      cancelable: true,
      view: window,
      clientX: cx,
      clientY: cy
    };
    el.dispatchEvent(new PointerEvent('pointerdown', opts));
    el.dispatchEvent(new MouseEvent('mousedown', opts));
    el.dispatchEvent(new PointerEvent('pointerup', opts));
    el.dispatchEvent(new MouseEvent('mouseup', opts));
    el.click();
  },

  runPrStep: function () {
    let url = window.location.href;
    if (url.includes('/login') || document.querySelector('input[type="password"]')) return 'LOGIN_REQUIRED';

    if (url.includes('/my-tasks') && !url.includes('open=')) {
      window.location.href = 'https://pr.social/tasks';
      return 'REDIRECT_TASKS';
    }

    let bodyText = document.body ? document.body.innerText : '';
    if (bodyText.includes('No tasks on Instagram right now')) return 'NO_TASKS';

    let allClickables = Array.from(document.querySelectorAll('button, a, div[role="button"], span[role="button"]'));

    // ১. নেটওয়ার্ক এরর বা ফুল টাস্ক স্কিপ
    let retry = allClickables.find(b => b.innerText && b.innerText.includes('Try again'));
    if (retry) {
      this.realClick(retry);
      return 'RETRY';
    }

    let nextTask = allClickables.find(b => b.innerText && b.innerText.includes('Next task'));
    if (bodyText.includes('All places are taken') && nextTask) {
      this.realClick(nextTask);
      return 'SKIPPED_FULL';
    }

    // ২. Task in progress থাকলে Continue চাপবে
    if (bodyText.includes('Task in progress') && !bodyText.includes('Open the profile') && !bodyText.includes('Open the post')) {
      let contBtn = allClickables.find(b => b.innerText && b.innerText.trim() === 'Continue');
      if (contBtn) {
        this.realClick(contBtn);
        return 'CONTINUED_TASK';
      }
    }

    // ৩. মোডালে Instagram লিংক থাকলে ওপেন করবে
    let igAnchor = Array.from(document.querySelectorAll('a')).find(a => a.href && a.href.includes('instagram.com/'));
    if (igAnchor) return 'OPEN_IG|' + igAnchor.href;

    let igTextEl = Array.from(document.querySelectorAll('span, div, p')).find(
      el => el.innerText && (el.innerText.includes('www.instagr') || el.innerText.includes('instagram.com/'))
    );
    if (igTextEl) {
      let m = igTextEl.innerText.match(/https?:\/\/[^\s]+/);
      if (m) return 'OPEN_IG|' + m[0];
    }

    // ৪. কাউন্টডাউন ('Start in 4s') চললে অপেক্ষা করবে
    if (/Start in \d+\s*s/i.test(bodyText)) {
      return 'COUNTDOWN_WAIT';
    }

    // ৫. মোডালের কমলা 'Start - $0.002' বাটনে আসল ক্লিক
    let startBtn = allClickables.find(b => {
      let txt = (b.innerText || b.textContent || '').replace(/\s+/g, ' ').trim();
      let rect = b.getBoundingClientRect();
      return rect.width > 20 && rect.height > 20 && (txt === 'Start' || txt.startsWith('Start -') || txt.startsWith('Start $')) && !b.disabled;
    });
    if (startBtn) {
      this.realClick(startBtn);
      return 'CLICKED_START';
    }

    // ৬. মোডাল খোলা থাকলে অপেক্ষা করবে
    if (url.includes('open=') || bodyText.includes('Open the profile') || bodyText.includes('Open the post') || bodyText.includes('Confirm your')) {
      return 'MODAL_OPEN_WAITING';
    }

    // ৭. টাস্ক লিস্টের একদম উপরের প্রথম দৃশ্যমান টাস্ক কার্ডে ক্লিক করা
    let cards = Array.from(document.querySelectorAll('div, li, a')).filter(el => {
      let t = (el.innerText || '').trim();
      let rect = el.getBoundingClientRect();
      return (
        (t.startsWith('Follow on Instagram') || t.startsWith('Like on Instagram')) &&
        !t.includes('On review') &&
        rect.width > 150 &&
        rect.height > 40 &&
        rect.height < 140
      );
    });

    if (cards.length > 0) {
      // কার্ডের ভেতরের টাইটেল টেক্সট বা সরাসরি কার্ডে ক্লিক পাঠানো
      let firstCard = cards[0];
      let titleEl = Array.from(firstCard.querySelectorAll('span, div, p')).find(
        el => el.innerText && (el.innerText.trim().startsWith('Follow on Instagram') || el.innerText.trim().startsWith('Like on Instagram'))
      );
      this.realClick(titleEl || firstCard);
      return 'OPENED_MODAL';
    }

    return 'SCANNING';
  },

  runIgStep: function (isPost) {
    if (window.location.href.includes('/accounts/login')) return 'LOGIN_REQUIRED';

    let cont = Array.from(document.querySelectorAll('button, div[role="button"]')).find(
      b => b.innerText && b.innerText.trim() === 'Continue'
    );
    if (cont) {
      this.realClick(cont);
      return 'CONTINUED';
    }

    if (isPost) {
      let unlike = document.querySelector('svg[aria-label="Unlike"]');
      if (unlike) return 'ALREADY_LIKED';
      let likeSvg = document.querySelector('svg[aria-label="Like"]');
      if (likeSvg) {
        let btn = likeSvg.closest('[role="button"]') || likeSvg.closest('button') || likeSvg.parentElement;
        if (btn) {
          this.realClick(btn);
          return 'LIKED';
        }
      }
      return 'LIKE_NOT_FOUND';
    } else {
      let btns = Array.from(document.querySelectorAll('header button, main button, div[role="button"]'));
      let followBtn = btns.find(
        b => b.innerText && (b.innerText.trim() === 'Follow' || b.innerText.trim() === 'Follow Back')
      );
      if (followBtn) {
        this.realClick(followBtn);
        return 'FOLLOWED';
      }
      let following = btns.find(
        b => b.innerText && (b.innerText.trim() === 'Following' || b.innerText.trim() === 'Requested')
      );
      if (following) return 'ALREADY_FOLLOWING';
      return 'FOLLOW_NOT_FOUND';
    }
  },

  runVerifyStep: function () {
    let btns = Array.from(document.querySelectorAll('button, a, div[role="button"]'));
    let chk = btns.find(
      b =>
        b.innerText &&
        (b.innerText.includes('Check my') || b.innerText.includes('Confirm your') || b.innerText.includes('Confirm'))
    );
    if (chk) {
      this.realClick(chk);
      return 'CHECKED';
    }
    return 'NO_CHECK';
  },

  runNextStep: function () {
    let n = Array.from(document.querySelectorAll('button, a')).find(
      b => b.innerText && b.innerText.trim().startsWith('Next')
    );
    if (n) this.realClick(n);
  }
};
