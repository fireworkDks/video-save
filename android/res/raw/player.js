(function () {
    'use strict';
    var expectedId = __EXPECTED_ID__;
    var diagnostics = {state: 'loading', players: 0};
    try {
        if (location.hostname !== 'www.douyin.com' ||
            !new RegExp('^/video/' + expectedId + '(?:/|$)').test(location.pathname)) {
            return {state: 'page', players: 0};
        }
        function allowed(value, requireMarker) {
            try {
                if (typeof value !== 'string' || !/^(https:\/\/|\/\/)/.test(value)) return null;
                var address = new URL(value, location.href);
                var marker = address.searchParams.get('__vid');
                if (address.protocol !== 'https:' || address.username || address.password ||
                    (address.port && address.port !== '443') ||
                    !/(^|\.)(douyinvod\.com|douyin\.com|bytecdn\.cn|ibytedtos\.com)$/.test(address.hostname)) return null;
                if (marker && marker !== expectedId || requireMarker && marker !== expectedId) return null;
                return address.href;
            } catch (error) { return null; }
        }
        function result(title, duration, candidates) {
            var urls = Array.from(new Set(candidates)).slice(0, 6);
            if (!urls.length) return null;
            return {video_id: expectedId, title: String(title || document.title || '抖音视频').slice(0, 500),
                duration: isFinite(duration) && duration > 0 ? duration : 0, urls: urls};
        }
        var domUrls = [];
        var domDuration = 0;
        document.querySelectorAll('video').forEach(function (player) {
            diagnostics.players++;
            var raw = [player.currentSrc, player.getAttribute('src')];
            player.querySelectorAll('source').forEach(function (source) { raw.push(source.src); });
            raw.forEach(function (value) {
                if (typeof value !== 'string' || !value) return;
                var valid = allowed(value, true);
                if (valid) {
                    domUrls.push(valid);
                    if (isFinite(player.duration)) domDuration = Math.max(domDuration, player.duration);
                }
            });
        });
        var heading = document.querySelector('h1');
        var fromDom = result(heading && heading.innerText, domDuration, domUrls);

        var resources = typeof performance !== 'undefined' ? performance.getEntriesByType('resource') : [];
        var resourceUrls = [];
        resources.slice(-1200).forEach(function (entry) {
            if (typeof entry.name !== 'string') return;
            try {
                var address = new URL(entry.name);
                if (!/(^|\.)douyinvod\.com$/.test(address.hostname)) return;
                var valid = allowed(entry.name, true);
                if (valid) resourceUrls.push(valid);
            } catch (ignored) { }
        });
        var fromResources = result(heading && heading.innerText, domDuration, resourceUrls);

        var visited = new Set();
        var budget = 18000;
        function urlsFrom(value, depth, output) {
            if (!value || depth > 9 || output.length >= 24) return;
            if (typeof value === 'string') {
                var valid = allowed(value, false);
                if (valid) output.push(valid);
            } else if (Array.isArray(value)) {
                value.slice(0, 24).forEach(function (entry) { urlsFrom(entry, depth + 1, output); });
            } else if (typeof value === 'object') {
                ['url_list', 'urlList', 'src', 'main_url', 'mainUrl', 'play_addr', 'playAddr',
                    'play_addr_h264', 'play_addr_265', 'bit_rate', 'bitRate', 'playApi', 'playUrl']
                    .forEach(function (key) { urlsFrom(value[key], depth + 1, output); });
            }
        }
        function search(value, depth) {
            if (!value || typeof value !== 'object' || depth > 24 || budget-- <= 0 || visited.has(value)) return null;
            visited.add(value);
            var ownId = value.aweme_id || value.awemeId || value.itemId || value.item_id || value.id;
            if (typeof ownId === 'string' && ownId === expectedId) {
                var media = value.video || (value.videoInfoRes && value.videoInfoRes.video);
                if (media) {
                    var urls = [];
                    var variants = [];
                    var rates = media.bit_rate || media.bitRate || [];
                    if (Array.isArray(rates)) rates.slice(0, 32).forEach(function (rate) {
                        var address = rate.play_addr || rate.playAddr;
                        if (address) variants.push({address: address, width: Number(address.width || rate.width || 0),
                            height: Number(address.height || rate.height || 0), bitrate: Number(rate.bit_rate || rate.bitRate || 0)});
                    });
                    var base = media.play_addr || media.playAddr || media.play_addr_h264;
                    if (base) variants.push({address: base, width: Number(base.width || media.width || 0),
                        height: Number(base.height || media.height || 0), bitrate: Number(media.bit_rate_value || 0)});
                    variants.sort(function (first, second) {
                        return second.width * second.height - first.width * first.height || second.bitrate - first.bitrate;
                    });
                    variants.forEach(function (variant) { urlsFrom(variant.address, 0, urls); });
                    if (!urls.length) urlsFrom(media, 0, urls);
                    var found = urls.length ? result(value.desc || value.title, Number(media.duration || 0) / 1000, urls.concat(domUrls, resourceUrls)) : null;
                    if (found) return found;
                }
            }
            var keys = Object.keys(value).slice(0, 250);
            for (var index = 0; index < keys.length; index++) {
                var foundChild = search(value[keys[index]], depth + 1);
                if (foundChild) return foundChild;
            }
            return null;
        }
        var roots = [window._ROUTER_DATA, window.__INITIAL_STATE__, window.__NEXT_DATA__, window.__UNIVERSAL_DATA_FOR_REHYDRATION__];
        document.querySelectorAll('video').forEach(function (player) {
            var ancestor = player;
            for (var level = 0; ancestor && level < 10; level++, ancestor = ancestor.parentElement) {
                Object.keys(ancestor).filter(function (key) { return key.indexOf('__reactProps$') === 0; })
                    .forEach(function (key) { roots.push(ancestor[key]); });
            }
        });
        var scripts = document.querySelectorAll('script[type="application/json"], script#RENDER_DATA, script#__NEXT_DATA__');
        for (var scriptIndex = 0; scriptIndex < scripts.length && scriptIndex < 24; scriptIndex++) {
            var content = scripts[scriptIndex].textContent || '';
            if (content.length > 5000000) continue;
            try { roots.push(JSON.parse(content)); }
            catch (error) {
                try { roots.push(JSON.parse(decodeURIComponent(content))); } catch (ignored) { }
            }
        }
        for (var rootIndex = 0; rootIndex < roots.length; rootIndex++) {
            var fromData = search(roots[rootIndex], 0);
            if (fromData) return fromData;
        }
        if (fromDom) return fromDom;
        if (fromResources) return fromResources;
        diagnostics.state = diagnostics.players ? 'media' : 'loading';
        if (/验证码|完成验证|安全验证/.test((document.body && document.body.innerText || '').slice(0, 12000))) diagnostics.state = 'verification';
        return diagnostics;
    } catch (error) { return {state: 'script', players: diagnostics.players}; }
})()
