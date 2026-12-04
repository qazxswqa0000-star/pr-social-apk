// Remote Automation Engine v2 - Matches exact mobile workflow from video_2
window.PR_REMOTE_ENGINE = {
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
      retry.click();
      return 'RETRY';
    }

    let nextTask = allClickables.find(b => b.innerText && b.innerText.includes('Next task'));
    if (bodyText.includes('All places are taken') && nextTask) {
      nextTask.click();
      return 'SKIPPED_FULL';
    }

    // ২. যদি আগের কোনো টাস্ক 'Task in progress' হয়ে থাকে, তবে Continue চাপবে
    if (bodyText.includes('Task in progress') && !bodyText.includes('Open the profile') && !bodyText.includes('Open the post')) {
      let contBtn = allClickables.find(b => b.innerText && b.innerText.trim() === 'Continue');
      if (contBtn) {
        contBtn.click();
        return 'CONTINUED_TASK';
      }
    }

    // ৩. যদি মোডালে 'Check my follow' বা 'Check my like' বাটন দৃশ্যমান থাকে (এবং আগে Instagram কাজ না হয়ে থাকে)
    let igAnchor = Array.from(document.querySelectorAll('a')).find(a => a.href && a.href.includes('instagram.com/'));
    if (igAnchor) return 'OPEN_IG|' + igAnchor.href;

    let igTextEl = Array.from(document.querySelectorAll('span, div, p')).find(
      el => el.innerText && (el.innerText.includes('www.instagr') || el.innerText.includes('instagram.com/'))
    );
    if (igTextEl) {
      let m = igTextEl.innerText.match(/https?:\/\/[^\s]+/);
      if (m) return 'OPEN_IG|' + m[0];
    }

    // ৪. কাউন্টডাউন চললে ('Start in 4 s') অপেক্ষা করবে
    if (/Start in \d+\s*s/i.test(bodyText)) {
      return 'COUNTDOWN_WAIT';
    }

    // ৫. পপআপ মোডালের কমলা 'Start - $0.0021' বাটনে ক্লিক
    let startBtn = allClickables.find(b => {
      let txt = (b.innerText || b.textContent || '').replace(/\s+/g, ' ').trim();
      return (txt === 'Start' || txt.startsWith('Start -') || txt.startsWith('Start $')) && !b.disabled;
    });
    if (startBtn) {
      startBtn.click();
      return 'CLICKED_START';
    }

    // ৬. যদি মোডাল ইতিমধ্যে খোলা থাকে
    if (bodyText.includes('Open the profile') || bodyText.includes('Open the post') || bodyText.includes('Confirm your')) {
      return 'MODAL_OPEN_WAITING';
    }

    // ৭. টাস্ক লিস্টের নতুন কার্ডে ক্লিক করে মোডাল ওপেন করা
    let cards = Array.from(document.querySelectorAll('div, li, a')).filter(el => {
      let t = (el.innerText || el.textContent || '').trim();
      return (
        (t.startsWith('Follow on Instagram') || t.startsWith('Like on Instagram')) &&
        !t.includes('On review') &&
        t.length < 180 &&
        el.children.length > 0
      );
    });
    if (cards.length > 0) {
      let targetCard = cards[cards.length - 1];
      targetCard.click();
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
      cont.click();
      return 'CONTINUED';
    }

    if (isPost) {
      let unlike = document.querySelector('svg[aria-label="Unlike"]');
      if (unlike) return 'ALREADY_LIKED';
      let likeSvg = document.querySelector('svg[aria-label="Like"]');
      if (likeSvg) {
        let btn = likeSvg.closest('[role="button"]') || likeSvg.closest('button') || likeSvg.parentElement;
        if (btn) {
          btn.click();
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
        followBtn.click();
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
      chk.click();
      return 'CHECKED';
    }
    return 'NO_CHECK';
  },

  runNextStep: function () {
    // Check my follow চাপার পর PR.SOCIAL নিজে থেকেই পরের টাস্ক মোডাল খোলে
    let n = Array.from(document.querySelectorAll('button, a')).find(
      b => b.innerText && b.innerText.trim().startsWith('Next')
    );
    if (n) n.click();
  }
};
