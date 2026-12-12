/* 机台台账离线壳：让 Chrome/Edge 支持「安装应用」 */
var CACHE = "nwp-shell-v3";
self.addEventListener("install", function(e){
  e.waitUntil(caches.open(CACHE).then(function(c){
    return c.addAll(["./", "./icon-192.png", "./favicon-32.png"]).catch(function(){});
  }).then(function(){ return self.skipWaiting(); }));
});
self.addEventListener("activate", function(e){
  e.waitUntil(self.clients.claim());
});
self.addEventListener("fetch", function(e){
  if (e.request.method !== "GET") return;
  e.respondWith(
    fetch(e.request).then(function(r){
      if (r && r.status === 200 && new URL(e.request.url).origin === location.origin){
        var cp = r.clone();
        caches.open(CACHE).then(function(c){ c.put(e.request, cp).catch(function(){}); });
      }
      return r;
    }).catch(function(){ return caches.match(e.request).then(function(m){ return m || caches.match("./"); }); })
  );
});
