/* NWP 打包桥接：把网页里的 blob:/data: 下载转存到系统「下载/NWP」目录 */
(function () {
  if (window.__nwpBridgeInstalled) return;
  window.__nwpBridgeInstalled = true;
  if (!window.Android || !window.Android.saveFile) return;

  function closestA(el) {
    while (el && el !== document) {
      if (el.tagName && el.tagName.toLowerCase() === 'a' && el.hasAttribute('download')) return el;
      el = el.parentNode;
    }
    return null;
  }

  function b64FromBuf(buf) {
    var bytes = new Uint8Array(buf), chunk = 0x8000, out = '', i;
    for (i = 0; i < bytes.length; i += chunk) {
      out += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(out);
  }

  function saveDataUrl(url, name) {
    var comma = url.indexOf(',');
    if (comma < 0) return;
    var meta = url.substring(5, comma);
    var mime = meta.split(';')[0] || 'application/octet-stream';
    var body = url.substring(comma + 1);
    if (meta.indexOf('base64') < 0) body = btoa(unescape(encodeURIComponent(decodeURIComponent(body))));
    window.Android.saveFile(name, mime, body);
  }

  function saveBlobUrl(url, name, mime) {
    var xhr = new XMLHttpRequest();
    xhr.open('GET', url, true);
    xhr.responseType = 'arraybuffer';
    xhr.onload = function () {
      try {
        window.Android.saveFile(name, mime || 'application/octet-stream', b64FromBuf(xhr.response));
      } catch (e) {
        alert('保存失败：' + (e && e.message ? e.message : e));
      }
    };
    xhr.onerror = function () { alert('保存失败：无法读取临时文件'); };
    xhr.send();
  }

  function saveUrl(url, name, mime) {
    if (!url) return;
    if (url.indexOf('data:') === 0) return saveDataUrl(url, name);
    saveBlobUrl(url, name, mime);
  }

  // 截图 / 导出：拦截 <a download href="blob:..."> 的自动点击
  document.addEventListener('click', function (e) {
    var a = closestA(e.target);
    if (!a) return;
    var href = a.getAttribute('href') || '';
    if (href.indexOf('blob:') !== 0 && href.indexOf('data:') !== 0) return;
    e.preventDefault();
    e.stopPropagation();
    var name = a.getAttribute('download') || ('导出_' + Date.now());
    saveUrl(href, name, '');
  }, true);


  // 转发：接管 navigator.share，交给系统分享面板
  if (window.Android && window.Android.shareFile) {
    try {
      Object.defineProperty(navigator, 'canShare', {
        configurable: true,
        value: function (data) { return !!(data && data.files && data.files.length); }
      });
      Object.defineProperty(navigator, 'share', {
        configurable: true,
        value: function (data) {
          return new Promise(function (resolve, reject) {
            var f = data && data.files && data.files[0];
            if (!f) { reject(new Error('没有可转发的文件')); return; }
            var fr = new FileReader();
            fr.onload = function () {
              var s = String(fr.result), i = s.indexOf(',');
              var ok = window.Android.shareFile(f.name || ('分享_' + Date.now()),
                f.type || 'application/octet-stream', s.substring(i + 1));
              if (ok) resolve(); else reject(new Error('转发失败'));
            };
            fr.onerror = function () { reject(new Error('读取文件失败')); };
            fr.readAsDataURL(f);
          });
        }
      });
    } catch (e) {}
  }

  // 预览图长按保存（原生层 setOnLongClickListener 会调用这里）
  window.__nwpSaveImage = function (src) {
    if (!src) return false;
    var ext = (src.indexOf('image/jpeg') >= 0 || src.indexOf('.jpg') >= 0) ? '.jpg' : '.png';
    saveUrl(src, '机台图片_' + Date.now() + ext, 'image/png');
    return true;
  };
})();
