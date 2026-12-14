(function () {
  var head = document.querySelector(".site-head");
  if (head) {
    var onScroll = function () {
      head.classList.toggle("is-scrolled", window.scrollY > 8);
    };
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
  }

  document.querySelectorAll("[data-copy]").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var wrap = btn.closest(".code-wrap");
      var pre = wrap && wrap.querySelector("pre");
      if (!pre) return;
      var text = pre.textContent;
      navigator.clipboard.writeText(text).then(
        function () {
          btn.classList.add("is-copied");
          btn.textContent = "Copied";
          window.setTimeout(function () {
            btn.classList.remove("is-copied");
            btn.textContent = "Copy";
          }, 2000);
        },
        function () {
          btn.textContent = "Failed";
        }
      );
    });
  });
})();