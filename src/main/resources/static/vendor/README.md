# vendor — 화면 라이브러리

인터넷 없이도 화면이 뜨도록 CDN 에서 받아 저장소에 넣은 파일입니다. 내용은 고치지 않습니다.
버전을 바꿀 때는 `vendor/<라이브러리>/<새 버전>/` 폴더를 새로 만들고 템플릿의 주소를 함께 바꿉니다.

| 라이브러리 | 버전 | 라이선스 | 넣은 파일 | 받은 주소 |
|---|---|---|---|---|
| admin-lte | 3.2.0 | MIT | `dist/css/adminlte.min.css`, `dist/js/adminlte.min.js` | https://cdn.jsdelivr.net/npm/admin-lte@3.2.0/ |
| bootstrap | 4.6.1 | MIT | `dist/css/bootstrap.min.css`, `dist/js/bootstrap.bundle.min.js` | https://cdn.jsdelivr.net/npm/bootstrap@4.6.1/ |
| jquery | 3.6.0 | MIT | `dist/jquery.min.js` | https://cdn.jsdelivr.net/npm/jquery@3.6.0/ |
| fontawesome-free (`@fortawesome/fontawesome-free`) | 5.15.4 | 아이콘 CC BY 4.0, 글꼴 SIL OFL 1.1, 코드 MIT | `css/all.min.css`, `webfonts/fa-{solid-900,regular-400,brands-400}.{woff2,woff}` | https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@5.15.4/ |
| chart.js | 2.9.4 | MIT | `dist/Chart.min.js` | https://cdn.jsdelivr.net/npm/chart.js@2.9.4/ |

- Font Awesome 은 `all.min.css` 가 `../webfonts/` 를 참조하므로 `css/` 와 `webfonts/` 의 상대 위치를 바꾸면 안 됩니다.
- webfonts 는 woff2·woff 만 넣었습니다. `all.min.css` 에는 eot·ttf·svg 주소도 남아 있지만, woff2·woff 를 지원하는 브라우저는 요청하지 않습니다.
- `.map` 파일은 넣지 않았습니다. 개발자 도구를 열면 `.map` 404 가 보일 수 있으나 화면 동작과 무관합니다.
