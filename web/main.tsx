import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { IonApp, IonButton, IonIcon, IonToggle, setupIonicReact } from '@ionic/react'
import {
  addOutline,
  arrowBackOutline,
  checkmarkCircle,
  chevronForward,
  refreshOutline,
  shieldCheckmarkOutline,
} from 'ionicons/icons'
import '@ionic/react/css/core.css'
import '@ionic/react/css/normalize.css'
import '@ionic/react/css/structure.css'
import '@ionic/react/css/typography.css'
import './style.css'
import emblem from '../app/src/main/res/drawable-nodpi/manat_emblem.webp'
import { Editor } from './Editor'
import { live, native, type Profile, type Snapshot, type Update } from './native'

setupIonicReact({ mode: 'md' })
declare global {
  interface Window {
    manatBack?: () => boolean
  }
}

function App() {
  const [data, setData] = useState<Snapshot>()
  const [page, go] = useState('home')
  const [selected, pick] = useState<Profile>()
  const [update, status] = useState<Update>()
  const [pending, stage] = useState(false)
  const [message, report] = useState('')
  const [checking, check] = useState(false)
  const [failed, fail] = useState(false)
  async function refresh() {
    setData(await native.snapshot())
    fail(false)
  }
  async function request(action?: string, enabled?: boolean) {
    try {
      status(await native.update({ action, enabled }))
      if (action === 'auto') await refresh()
    } catch (e) {
      alert((e as Error).message)
    }
  }
  async function checkLive(manual: boolean) {
    check(true)
    try {
      const result = await live.check({ manual })
      stage(result.pending)
      report(result.pending ? '새 화면을 적용할 수 있습니다.' : manual ? '최신 상태입니다.' : '')
    } catch (e) {
      if (manual) report((e as Error).message)
    } finally {
      check(false)
    }
  }
  useEffect(() => {
    function resume() {
      refresh().catch(() => fail(true))
      void request()
    }
    resume()
    const listener = native.addListener('resume', () => {
      native
        .snapshot()
        .then((latest) => {
          setData(latest)
          fail(false)
          if (latest.auto) void checkLive(false)
        })
        .catch(() => fail(true))
      void request()
    })
    return () => {
      listener.then((l) => l.remove())
    }
  }, [])
  useEffect(() => {
    if (!data) return
    live
      .ready()
      .then(() => request())
      .catch((e) => report(e.message))
    if (data.auto) void checkLive(false)
  }, [data?.auto])
  useEffect(() => {
    if (!data) return
    const due = Math.min(...data.profiles.map((p) => p.due || Infinity))
    if (isFinite(due)) {
      const id = setTimeout(refresh, Math.max(1, due - Date.now()))
      return () => clearTimeout(id)
    }
  }, [data])
  useEffect(() => {
    if (!update?.busy && !update?.checking) return
    const timer = setTimeout(() => request(), 500)
    return () => clearTimeout(timer)
  }, [update])
  function home() {
    go('home')
    void refresh()
  }
  useEffect(() => {
    window.manatBack = () => {
      if (page === 'home') return false
      home()
      return true
    }
    void live.setBusy({ busy: page === 'editor' })
    document.querySelector('.scroll')?.scrollTo(0, 0)
    if (page === 'updates') void request()
  }, [page])
  function edit(p?: Profile) {
    pick(p)
    go('editor')
  }
  async function open(p: Profile) {
    if (!p.due) return edit(p)
    const detail = (s: Profile['current']) => [s.name, s.hours, s.labels.join(', ')].join('\n')
    if (
      confirm(
        detail(p.current) +
          '\n\n' +
          new Date(p.due).toLocaleString('ko-KR') +
          (p.target ? '까지 두 일정을 모두 적용합니다.\n\n변경 후 · ' + detail(p.target) : '에 삭제됩니다.') +
          '\n\n예약을 취소할까요?',
      )
    ) {
      await native.change({ id: p.id, action: 'cancel' })
      await refresh()
    }
  }
  if (!data)
    return (
      <IonApp>
        <div className="loading">
          {failed ? <IonButton onClick={refresh}>다시 불러오기</IonButton> : 'Manat'}
        </div>
      </IonApp>
    )
  return (
    <IonApp>
      <div className="scroll">
        {page === 'home' && (
          <>
            <header>
              <img className="logo" src={emblem} alt="" />
              <h1>Manat</h1>
              <IonButton fill="clear" onClick={() => go('updates')}>
                <IonIcon slot="start" icon={refreshOutline} />
                {pending || update?.release ? '새 버전' : '업데이트'}
              </IonButton>
            </header>
            <main>
              <section className="hero">
                <img
                  src="/poster.webp"
                  alt=""
                  onLoad={({ currentTarget: image }) => {
                    image.style.maxWidth = image.naturalWidth / window.devicePixelRatio + 'px'
                    image.style.maxHeight = image.naturalHeight / window.devicePixelRatio + 'px'
                  }}
                />
                <div>
                  <h2>
                    <IonIcon icon={shieldCheckmarkOutline} /> 앱 차단 {data.enabled ? '켜짐' : '꺼짐'}
                  </h2>
                  <p>{data.enabled ? '프로파일 시간에 맞춰 차단합니다.' : '접근성 권한이 필요합니다.'}</p>
                  {data.enabled ? (
                    <strong>
                      <IonIcon icon={checkmarkCircle} /> 권한 있음
                    </strong>
                  ) : (
                    <IonButton
                      onClick={() => {
                        if (confirm(data.disclosure)) void native.access()
                      }}
                    >
                      접근성 설정
                    </IonButton>
                  )}
                </div>
              </section>
              <section>
                <div className="row">
                  <h2>내 프로파일</h2>
                  <IonButton onClick={() => edit()}>
                    <IonIcon slot="start" icon={addOutline} />새 프로파일
                  </IonButton>
                </div>
                {!data.profiles.length && (
                  <button className="card empty" onClick={() => edit()}>
                    <IonIcon icon={addOutline} />
                    <h3>첫 프로파일 만들기</h3>
                    <p>
                      집중할 요일과 시간을 정하고
                      <br />
                      차단할 앱을 연결하세요.
                    </p>
                  </button>
                )}
                {data.profiles.map((p) => (
                  <button key={p.id} className="card profile" onClick={() => open(p)}>
                    <div className="row">
                      <h3>{p.current.name}</h3>
                      <IonIcon icon={chevronForward} />
                    </div>
                    <strong>{p.current.hours}</strong>
                    <p>
                      {p.current.labels.length
                        ? '앱 ' +
                          p.current.apps.length +
                          '개 · ' +
                          p.current.labels.slice(0, 3).join(', ') +
                          (p.current.labels.length > 3 ? ' 외' : '')
                        : '연결된 앱 없음 · 탭하여 연결'}
                    </p>
                    {!!p.due && (
                      <small>
                        {p.target ? '변경' : '삭제'} 예약 · {new Date(p.due).toLocaleString('ko-KR')}
                      </small>
                    )}
                  </button>
                ))}
              </section>
            </main>
          </>
        )}
        {page === 'editor' && <Editor data={data} profile={selected} close={home} refresh={refresh} />}
        {page === 'updates' && (
          <>
            <header>
              <IonButton fill="clear" aria-label="뒤로" onClick={home}>
                <IonIcon icon={arrowBackOutline} />
              </IonButton>
              <h2>업데이트</h2>
            </header>
            <main>
              <section>
                <div className="card">
                  <IonToggle checked={data.auto} onIonChange={(e) => request('auto', e.detail.checked)}>
                    자동 업데이트 확인
                  </IonToggle>
                </div>
                <div className="card">
                  <h2>라이브 업데이트</h2>
                  <p>
                    {update?.live ? '화면 버전 ' + update.live : '내장 화면'} · 앱을 다시 설치하지 않고 화면과
                    일러스트를 바꿉니다.
                  </p>
                  <p>{message}</p>
                  <IonButton
                    disabled={checking}
                    onClick={() =>
                      pending ? live.activate().catch((e) => report(e.message)) : checkLive(true)
                    }
                  >
                    {checking ? '확인 중…' : pending ? '새 화면 적용' : '내부만 업데이트'}
                  </IonButton>
                </div>
              </section>
              {update && (
                <section>
                  <div className="card">
                    <h2>Manat v{update.version}</h2>
                    <p>차단 기능이나 권한 변경에는 APK 설치가 필요합니다.</p>
                    <p>{update.message}</p>
                    <IonButton
                      disabled={update.busy}
                      onClick={() =>
                        request(update.install ? 'install' : update.release ? 'download' : 'check')
                      }
                    >
                      {update.install
                        ? '설치하기'
                        : update.release
                          ? 'v' + update.release + ' 다운로드'
                          : '새 버전 확인'}
                    </IonButton>
                  </div>
                  <div className="card">
                    <h2>추천 설정 v{update.revision}</h2>
                    <p>새 프로파일의 추천 시간과 안내 문구만 갱신합니다.</p>
                    <p>{update.content}</p>
                    <IonButton fill="outline" disabled={update.checking} onClick={() => request('content')}>
                      추천 설정 업데이트
                    </IonButton>
                  </div>
                </section>
              )}
            </main>
          </>
        )}
      </div>
    </IonApp>
  )
}
createRoot(document.getElementById('root')!).render(<App />)
