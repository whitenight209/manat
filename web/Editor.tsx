import { useEffect, useState } from 'react'
import { IonButton, IonIcon, IonToggle } from '@ionic/react'
import { arrowBackOutline, searchOutline, trashOutline } from 'ionicons/icons'
import { native, type Snapshot, type Profile, type App, type Day } from './native'

const days = [...'월화수목금토일']
function time(m: number) {
  return [Math.floor(m / 60), m % 60].map((n) => String(n).padStart(2, '0')).join(':')
}
function Times({ day, label, set }: { day: Day; label: string; set: (change: Partial<Day>) => void }) {
  return (
    <div className="times">
      {label && <strong>{label}</strong>}
      {(['start', 'end'] as const).map((key) => (
        <label key={key}>
          {key === 'start' ? '시작' : day.end < day.start ? '다음 날 종료' : '종료'}
          <input
            type="time"
            required
            value={time(day[key])}
            onChange={(e) => {
              if (!e.target.value) return
              const [h, m] = e.target.value.split(':').map(Number)
              set({ [key]: h * 60 + m })
            }}
          />
        </label>
      ))}
    </div>
  )
}

export function Editor({
  data,
  profile,
  close,
  refresh,
}: {
  data: Snapshot
  profile?: Profile
  close: () => void
  refresh: () => Promise<void>
}) {
  const old = profile?.current
  const [name, setName] = useState(old?.name ?? '')
  const [selected, select] = useState(old?.apps ?? [])
  const [week, setWeek] = useState(
    old?.week ??
      days.map(() => ({
        enabled: true,
        start: old?.start ?? data.start,
        end: old?.end ?? data.end,
      })),
  )
  const first = week.find((d) => d.enabled) ?? week[0]
  const [separate, split] = useState(week.some((d) => d.start !== first.start || d.end !== first.end))
  const [apps, setApps] = useState<App[]>()
  const [filter, setFilter] = useState(false)
  const [query, search] = useState('')
  const [saving, setSaving] = useState(false)
  useEffect(() => {
    native
      .apps()
      .then(({ apps }) => {
        const linked = old?.apps ?? []
        for (const pkg of linked)
          if (!apps.some((a) => a.pkg === pkg)) apps.push({ pkg, label: '설치되지 않은 앱' })
        setApps(
          apps.sort(
            (a, b) =>
              Number(linked.includes(b.pkg)) - Number(linked.includes(a.pkg)) ||
              a.label.localeCompare(b.label, 'ko'),
          ),
        )
      })
      .catch(() => alert('앱 목록을 불러오지 못했습니다.'))
  }, [profile?.id])
  const shown = apps?.filter(
    (a) =>
      (!filter || selected.includes(a.pkg)) &&
      (a.label + ' ' + a.pkg).toLowerCase().includes(query.trim().toLowerCase()),
  )
  async function change(action: 'delete' | 'save') {
    if (saving) return
    if (
      action === 'delete' &&
      !confirm(
        old?.apps.length
          ? '24시간 후 삭제됩니다. 그동안 차단은 유지됩니다. 삭제를 예약할까요?'
          : '프로파일을 삭제할까요?',
      )
    )
      return
    if (action === 'save') {
      if (!name.trim()) return alert('프로파일 이름을 입력하세요.')
      if (!week.some((d) => d.enabled)) return alert('요일을 하나 이상 선택하세요.')
      if (week.some((d) => d.enabled && d.start === d.end))
        return alert('시작과 종료 시간을 다르게 설정하세요.')
    }
    setSaving(true)
    try {
      await native.change({ action, id: profile?.id, schedule: { name, apps: selected, week } })
      await refresh()
      close()
    } catch (e) {
      alert((e as Error).message)
      setSaving(false)
    }
  }
  return (
    <>
      <header>
        <IonButton fill="clear" aria-label="취소" onClick={close}>
          <IonIcon icon={arrowBackOutline} />
        </IonButton>
        <h2>{profile ? '프로파일 편집' : '새 프로파일'}</h2>
        <IonButton disabled={saving} onClick={() => change('save')}>
          저장
        </IonButton>
      </header>
      <main>
        <section className="card">
          <label>
            프로파일 이름
            <input placeholder="예) 오전 업무" value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <h3>반복 요일</h3>
          <div className="presets">
            {['매일', '평일', '주말'].map((preset, i) => (
              <button
                key={preset}
                onClick={() =>
                  setWeek(week.map((d, j) => ({ ...d, enabled: i === 0 || (i === 1 ? j < 5 : j >= 5) })))
                }
              >
                {preset}
              </button>
            ))}
          </div>
          <div className="days">
            {week.map((d, i) => (
              <button
                key={i}
                aria-pressed={d.enabled}
                onClick={() => setWeek(week.map((w, j) => (j === i ? { ...w, enabled: !w.enabled } : w)))}
              >
                {days[i]}
              </button>
            ))}
          </div>
          <IonToggle
            checked={separate}
            onIonChange={(e) => {
              split(e.detail.checked)
              if (!e.detail.checked) setWeek(week.map((d) => ({ ...first, enabled: d.enabled })))
            }}
          >
            요일별로 다른 시간 설정
          </IonToggle>
          {separate ? (
            week.map(
              (d, i) =>
                d.enabled && (
                  <Times
                    day={d}
                    key={i}
                    label={days[i]}
                    set={(change) => setWeek(week.map((w, j) => (i === j ? { ...w, ...change } : w)))}
                  />
                ),
            )
          ) : (
            <Times day={first} label="" set={(change) => setWeek(week.map((d) => ({ ...d, ...change })))} />
          )}
          {!old && <p>{data.tip}</p>}
          <p>요일 제외, 시간 단축, 앱 연결 해제는 24시간 후 적용됩니다.</p>
          {profile && (
            <IonButton disabled={saving} fill="clear" color="danger" onClick={() => change('delete')}>
              <IonIcon slot="start" icon={trashOutline} />
              삭제
            </IonButton>
          )}
        </section>
        <section className="card">
          <div className="row">
            <h2>앱 연결</h2>
            <IonButton fill="clear" onClick={() => setFilter(!filter)}>
              {filter ? '전체 보기' : '선택됨'} · {selected.length}
            </IonButton>
          </div>
          <label className="search">
            <IonIcon icon={searchOutline} />
            <input
              type="search"
              placeholder="앱 이름 검색"
              value={query}
              onChange={(e) => search(e.target.value)}
            />
          </label>
          {!shown?.length && <p>{!apps ? '앱을 불러오는 중…' : '표시할 앱이 없습니다.'}</p>}
          {shown?.map((a) => (
            <label className="app" key={a.pkg}>
              {a.icon && <img loading="lazy" alt="" src={'data:image/png;base64,' + a.icon} />}
              <span>
                {a.label}
                <small>{a.pkg}</small>
              </span>
              <input
                type="checkbox"
                checked={selected.includes(a.pkg)}
                onChange={(e) =>
                  select(e.target.checked ? [...selected, a.pkg] : selected.filter((pkg) => pkg !== a.pkg))
                }
              />
            </label>
          ))}
        </section>
      </main>
    </>
  )
}
