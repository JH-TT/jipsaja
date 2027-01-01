# 집사자

소득, 모은 돈, 기존 대출을 넣으면 살 수 있는 집값의 상한을 보여 주는 아이폰용 웹앱입니다.

| 폴더 | 내용 |
| --- | --- |
| `core` | 대출 규제(LTV, DSR, 집값별 한도)와 세금 계산. 순수 Java |
| `web` | `core`를 [TeaVM](https://teavm.org/)으로 JavaScript로 바꾸는 입구 |
| `collector` | 국토교통부 아파트 매매 실거래가를 JSON으로 모으는 배치 |
| `site` | 화면(HTML, CSS, JavaScript) |

## 실행

Java 21과 Maven이 필요합니다.

```sh
./build.sh                                  # 테스트 후 dist/ 생성
DATA_GO_KR_KEY=... java -cp collector/target/classes kr.jipsaja.collector.Main dist/data
python3 -m http.server -d dist              # http://localhost:8000
```

실거래가 자료가 없어도 예산 계산은 동작합니다.

## 화면 스타일

색, 글자 크기, 표, 입력은 `site/style.css`에 있습니다. 새 화면도 여기 있는 것을 먼저 씁니다.

- 색은 변수로만 씁니다. 강조색(`--roof`)은 누를 수 있는 것과 대출 금액에만 쓰고, 그림자와 그라데이션은 쓰지 않습니다.
- 카드로 감싸지 않고 여백과 1px 선(`--line`)으로 나눕니다. 모서리는 `--radius`입니다.
- 화면 제목 `h2.title`, 묶음 이름 `h3`, 결과 금액 `.lead` + `.big`, 보조 설명 `.hint`
- 이름과 값은 `dl > div > dt + dd`, 합계를 펼쳐 보는 줄은 `details.sum`
- 입력은 `.field` 안에 `label`, `.money`(또는 `select`, 체크박스), `.hint`, `details.help` 순서로 넣습니다.
- 버튼은 기본이 강조색이고, 덜 중요한 버튼은 `.quiet`입니다.

## 지도와 환경 점수

- 지도 그림은 [OpenFreeMap](https://openfreemap.org/)을 [MapLibre GL JS](https://maplibre.org/maplibre-gl-js/docs/)로 그립니다. 키가 필요 없습니다.
- 단지, 역, 학교, 마트, 공원, 병원 위치는 `collector/src/main/resources/places.tsv`에 있습니다. [OpenStreetMap](https://www.openstreetmap.org/copyright) 자료(ODbL)이고, Actions의 **위치 자료 갱신**을 실행하면 새로 받아 커밋합니다. 몇 달에 한 번이면 충분합니다.
- 지하철역은 수집할 때 `data/stations.geojson`으로 내보내 모든 지도에 점과 이름으로 표시합니다.
- 실거래 자료에는 좌표가 없어 지번으로 위치를 찾습니다. 지번별 위치는 `collector/src/main/resources/parcels.tsv.gz`에 있고, 국토교통부 [연속지적도형정보](https://www.data.go.kr/data/15045882/fileData.do)(CC BY)를 `ParcelUpdater`로 가공한 것입니다.
- 다시 만들려면 Actions의 **거래 지번 모으기**를 실행하고, VWorld에서 시도별 `AL_D002_*.zip`을 받은 뒤 `java collector/src/main/java/kr/jipsaja/collector/ParcelUpdater.java collector/src/main/resources/parcels.tsv.gz collector/jibuns.tsv AL_D002_11_*.zip AL_D002_28_*.zip AL_D002_41_*.zip`을 실행합니다.
- 지번으로 못 찾으면 `Locator`가 단지 이름과 동으로 맞춥니다. 확실하지 않으면 비워 두고, 그런 단지는 목록에만 나옵니다.
- 배점은 `site/homes.js`의 `ENV`에서 바꿉니다.

## 추천과 단지 평가

- 고른 단지를 지도에 보여 줄 때는 `site/pins.js`의 `pinMap`을 씁니다. 목록에서 누른 단지로 지도를 옮기는 것은 `focus`입니다.
- 추천 후보는 `site/ai.js`가 기기 안에서 고릅니다. 비중은 `GOALS`에서 바꿉니다.
- AI 답변은 Claude 앱이나 웹을 질문이 채워진 상태로 열어 받습니다. 공개 저장소라 API 키를 두지 않습니다. 긴 질문은 주소에 담지 않고 복사해 붙여 넣게 합니다.
- 질문에 연소득, 모은 돈, 기존 대출은 넣지 않습니다. 보내는 내용을 바꾸면 화면의 안내도 함께 바꿉니다.

## 몸테크 후보

- `site/rebuild.js`가 예산 안의 낡은 단지를 기기 안에서 고릅니다. 비중은 `WEIGHTS`, 기준 나이는 `LEGAL_AGE`에서 바꿉니다.
- 새 아파트와의 값 차이는 같은 동의 10년 이내 단지와 비교하고, 세 곳이 안 되면 시군구 전체와 비교합니다.
- 재건축 단계는 `collector/src/main/resources/projects.tsv`에 있고 `Projects`가 단지와 이름으로 맞춥니다. 1년에 한 번 나오는 [전국 도시정비사업 통합 데이터](https://www.data.go.kr/data/15160169/fileData.do)를 받아 저장소 맨 위에서 `java -cp collector/target/classes kr.jipsaja.collector.Projects 원본.csv 기준일`을 실행하면 갱신됩니다. `site/rebuild.js`의 `STAGE_DATE`와 `index.html`의 안내에 적힌 시점도 고칩니다.
- 규제지역(`REGULATED`)은 모두 투기과열지구이자 토지거래허가구역이라고 보고 안내합니다. 지정이 달라지면 문구도 고칩니다.

## 배포

`main`에 올리거나 매일 오전 6시(한국 시간)가 되면 GitHub Actions가 자료를 모아 GitHub Pages에 배포합니다.

1. 저장소 Settings > Pages > Source를 **GitHub Actions**로 바꿉니다.
2. [아파트 매매 실거래가 자료](https://www.data.go.kr/data/15126469/openapi.do)를 활용신청하고, 받은 키를 저장소 Secrets에 `DATA_GO_KR_KEY`로 넣습니다.

## 규제가 바뀌면

- LTV, 스트레스 금리: `core`의 `Area`, `RateType`
- 집값별 한도, DSR, 기준일: `core`의 `Calculator`
- 디딤돌, 신생아 특례, 보금자리론의 자격·한도·금리: `core`의 `PolicyLoans`. 보금자리론 금리는 매달, 디딤돌 순자산 기준은 매년 바뀝니다.
- 전세 보증금과 전세대출을 내 돈과 상환액에 넣는 방식: `core`의 `Jeonse`
- 규제지역 지정: `collector/src/main/resources/regions.csv`와 `site/app.js`의 `AREAS`

지방 스트레스 금리 0.75%p는 2027년 6월 30일까지입니다. 입력값은 사용자의 기기에만 저장되고, 사용자가 Claude에게 물어볼 때만 예산이 질문에 담겨 나갑니다.
