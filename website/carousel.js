// 功能幻灯片：滑动本身靠 CSS scroll-snap，这里只负责箭头、圆点、键盘左右键和“当前张”的高亮。
// 没有 JS 时幻灯片照样可以用手指或触控板左右滑动，只是没有箭头和圆点。
document.documentElement.classList.add('js');

document.querySelectorAll('.carousel').forEach(function (carousel) {
  var track = carousel.querySelector('.track');
  var slides = Array.prototype.slice.call(track.children);
  var nav = carousel.querySelector('.carousel-nav');
  var prev = carousel.querySelector('.prev');
  var next = carousel.querySelector('.next');
  var dots = Array.prototype.slice.call(carousel.querySelectorAll('.dot'));
  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  var current = -1;

  function indexFromScroll() {
    var step = slides.length > 1 ? slides[1].offsetLeft - slides[0].offsetLeft : 1;
    return Math.max(0, Math.min(slides.length - 1, Math.round(track.scrollLeft / step)));
  }

  function mark(i) {
    if (i === current) return;
    current = i;
    slides.forEach(function (s, k) { s.classList.toggle('current', k === i); });
    dots.forEach(function (d, k) { d.setAttribute('aria-current', k === i ? 'true' : 'false'); });
    prev.disabled = i === 0;
    next.disabled = i === slides.length - 1;
  }

  function go(i) {
    i = Math.max(0, Math.min(slides.length - 1, i));
    track.scrollTo({ left: slides[i].offsetLeft, behavior: reduceMotion.matches ? 'auto' : 'smooth' });
    mark(i);
  }

  var ticking = false;
  track.addEventListener('scroll', function () {
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(function () { ticking = false; mark(indexFromScroll()); });
  }, { passive: true });

  prev.addEventListener('click', function () { go(current - 1); });
  next.addEventListener('click', function () { go(current + 1); });
  dots.forEach(function (d, k) { d.addEventListener('click', function () { go(k); }); });

  carousel.addEventListener('keydown', function (e) {
    if (e.key === 'ArrowLeft') { e.preventDefault(); go(current - 1); }
    else if (e.key === 'ArrowRight') { e.preventDefault(); go(current + 1); }
  });

  // 点击露出来的那一小截下一张，也切过去
  slides.forEach(function (s, k) {
    s.addEventListener('click', function () { if (k !== current) go(k); });
  });

  nav.hidden = false;
  mark(indexFromScroll());
});
