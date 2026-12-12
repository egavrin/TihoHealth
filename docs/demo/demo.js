/* A self-contained sample. No network, file access, microphone, AI or persistent storage. */
'use strict';

const one = q => document.querySelector(q);
const demo = one('#journal');
const dialog = one('#detail');
const audio = one('#voice');
const narrow = matchMedia('(max-width: 905px)');
const media = {
  lake: '../../app/src/main/res/drawable-nodpi/lake.webp',
  en: ['visit-en.mp3', 'harbor-1.jpg', 'harbor-2.jpg'],
  ru: ['visit-ru.mp3', 'mayak-1.jpg', 'mayak-2.jpg']
};
let lang = location.hash === '#ru' ? 'ru' : 'en';
const t = (en, ru) => lang === 'en' ? en : ru;
const goal = () => t('I need to book a routine visit.', 'Хочу записаться на плановый приём.');
const filename = () => t('Harbor visit.pdf', 'Памятка Маяка.pdf');
const bring = () => t('What should I bring?', 'Что взять с собой?');
const meet = () => t('Where do we meet?', 'Где встречаемся?');
const quote = page => page === 2 ? t('Bring the blue folder.', 'Возьмите синюю папку.') :
    t('Meet in the South Room.', 'Встречаемся в Южном зале.');
const booking = () => t('Book an appointment', 'Записаться на приём');
const day = () => t('December 13', '13 декабря');
const source = () => t('From your note', 'Из записи') + ' · ' + day();
const talk = () => t('Conversation', 'Диалог');
const timeline = () => t('Timeline', 'Лента');
const reminder = () => t('Reminder', 'Напоминание');
const settings = () => t('Settings', 'Настройки');
const today = () => t('Today', 'Сегодня');
const suggestion = () => t('A reminder to book the visit?', 'Напомнить записаться на приём?');
const evidence = () => t('Why now', 'Почему сейчас');
const timeChoice = () => t('Choose a time', 'Выбрать время');
const enable = () => t('Suggest reminders on Today', 'Предлагать напоминания на «Сегодня»');
const pageName = p => t('Page ' + p + ' of 2', 'Страница ' + p + ' из 2');
const original = p => t('Original · page ' + p + ' of 2', 'Оригинал · стр. ' + p + ' из 2');
const chapters = () => [
  t('Leave a thought', 'Запишите мысль'),
  t('Check the suggestion', 'Проверьте подсказку'),
  t('Find the original', 'Найдите оригинал')
];

function initial() {
  return {
    screen: 'today', draft: goal(), clip: null, entries: [], selected: null, intention: null,
    hints: false, dismissed: false, paused: false, alert: null, file: false,
    question: '', turn: null, page: 1, returnTo: 'today', receipt: '', undo: null
  };
}
let state = initial();
const inFile = () => ['file', 'original'].includes(state.screen);
const canOffer = () => state.intention && state.hints && !state.alert && !state.dismissed && !state.paused;
const isPlan = s => /^(?:i (?:need|want|plan) to book a (?:routine )?(?:visit|appointment)|(?:я )?(?:хочу|надо|нужно) записаться на (?:плановый )?при[её]м)[.!]?$/i.test(s);
const esc = value => String(value).replace(/[&<>"']/g, c =>
    ({'&':'&amp;', '<':'&lt;', '>':'&gt;', '"':'&quot;', "'":'&#39;'})[c]);
const icon = name => '<svg aria-hidden="true" focusable="false"><use href="#g-' + name + '"/></svg>';
const action = (id, html, klass = '', label = '') => '<button type="button" data-action="' + id +
    '" class="' + klass + '"' + (label ? ' aria-label="' + esc(label) + '" title="' + esc(label) + '"' : '') + '>' + html + '</button>';
const ic = (id, name, hint) => action(id, icon(name), 'icon', hint);
const row = (id, glyph, text, sub = '') => action(id, (glyph ? icon(glyph) : '') + '<span>' +
    '<span>' + esc(text) + '</span>' + (sub ? '<small>' + esc(sub) + '</small>' : '') + '</span>' + icon('arrow'), 'line');
const small = text => '<p class="small muted">' + esc(text) + '</p>';
const eyebrow = text => '<p class="eyebrow">' + esc(text) + '</p>';
const questionLabel = () => t('Ask or add a note', 'Вопрос или заметка к файлу');
const ask = () => t('Ask or leave a note', 'Спросите или запишите');
const realPage = p => '<img src="' + media[lang][p] + '" alt="' +
    esc(pageName(p) + '. ' + (p === 1 ?
      t('Enter from the riverside. Turn right on the ground floor. Meet in the South Room. What has changed since the last visit? What would you like to discuss?',
        'Вход со стороны набережной. На первом этаже поверните направо. Встречаемся в Южном зале. Что изменилось с прошлой встречи? Что вы хотели бы обсудить?') :
      t('Bring the blue folder. Put your list of questions inside. Show this guide at the front desk.',
        'Возьмите синюю папку. Вложите в неё список вопросов. Покажите памятку у стойки регистрации.'))) + '">';
const pageAction = n => row('page-' + n, 'paper', original(n));

function guide() {
  const [first, second, third] = chapters();
  const file = [3, third + '.', t('The clinic sent a sample PDF. Ask what to bring and check the original page.',
      'В памятке две страницы. Спросите, что взять с собой, и проверьте ответ по оригиналу.'),
      t('Open the PDF', 'Открыть PDF'), 'attach'];
  if (state.screen === 'original') return [3, t('The original.', 'Оригинал.'),
    t('This page is from the actual sample PDF. Tap it to zoom or turn the page.',
      'Это страница исходной памятки. Увеличьте её или перейдите на другую страницу.'),
    t('Back to the answer', 'Назад к ответу'), 'return-file'];
  if (state.screen === 'file') {
    if (state.turn?.page) return [3, third + '.',
      t('There’s the answer, in the words of the guide. Open the source to check it.',
        'Вот ответ из памятки. Откройте нужную страницу и сверьте текст.'),
      t('Open page ', 'Открыть стр. ') + state.turn.page, 'page-' + state.turn.page];
    if (state.turn) return [3, t('No match.', 'Совпадений нет.'),
      t('This demo knows only the two sample answers. Ask what to bring or where to meet.',
        'В демо есть два ответа из памятки. Спросите, что взять с собой или где встречаться.'),
      t('Try the example', 'Спросить по примеру'), 'bring'];
    return [3, third + '.', file[2], t('Ask the question', 'Задать вопрос'), 'send'];
  }
  if (state.screen === 'voice') return [1, t('Check the words.', 'Проверьте текст.'),
    t('This is a sample recording. Change the transcript if you like. The microphone stays off.',
      'Это готовая запись. Можете поправить расшифровку. Микрофон выключен.'),
    t('Send the note', 'Отправить запись'), 'send'];
  if (state.screen === 'note' && state.selected) {
    const onGoal = state.selected === state.intention;
    return [onGoal ? 2 : 1, t('Note saved.', 'Запись сохранена.'),
      onGoal && !state.hints && !state.alert ?
        t('A note can be enough. Turn on suggestions to see a possible next step on Today.',
          'Можно оставить всё как есть. Включите подсказки, чтобы увидеть следующий шаг на экране «Сегодня».') :
        t('This entry is in the demo timeline. You can open it again or continue with the sample document.',
          'Эта запись теперь в ленте демо. Откройте её снова или перейдите к памятке.'),
      onGoal && !state.hints && !state.alert ? enable() : t('Open timeline', 'Открыть ленту'),
      onGoal && !state.hints && !state.alert ? 'enable' : 'timeline'];
  }
  if (state.screen === 'today' && canOffer()) return [2, second + '.',
    t('What prompted this? Check the original note before deciding whether to set a reminder.',
      'Почему появилась подсказка? Сверьтесь с записью и решите, нужно ли напоминание.'),
    evidence(), 'why'];
  if (state.alert && state.screen === 'today') return [2, t('Time chosen.', 'Время выбрано.'),
    t('The demo keeps the reminder in its timeline. Your phone won’t ring. Now try the sample PDF.',
      'Время видно в ленте демо. Телефон не будет звонить. Теперь попробуйте открыть памятку.'),
    file[3], 'attach'];
  if (state.screen === 'timeline' || state.screen === 'care' || state.paused || state.dismissed) return file;
  if (state.screen === 'settings') return [1, settings() + '.',
    t('Change the language or restart. Everything in this demo disappears when you reload.',
      'Смените язык или начните сначала. При перезагрузке все данные демо исчезнут.'), today(), 'today'];
  return [1, first + '.', t('There’s a visit you want to book. Send the note in the journal to see what happens next.',
    'Вы хотели записаться на приём. Отправьте заметку в дневник и посмотрите, что будет дальше.'),
    t('Send the note', 'Отправить запись'), 'send'];
}

function renderGuide() {
  const [n, title, story, cta, act] = guide();
  one('#title').textContent = title;
  one('#story').textContent = story;
  one('#next').innerHTML = esc(cta) + icon('go');
  one('#next').dataset.action = act;
  one('#count').textContent = '0' + n + ' \u00a0/ \u00a0 03';
  one('#segments').querySelectorAll('span').forEach((s, i) => s.classList.toggle('reached', i < n));
  one('#chapters').setAttribute('aria-label', t('Demo chapters', 'Шаги демонстрации'));
  one('#chapters').innerHTML = chapters().map((label, i) =>
    '<button type="button" class="chapter" data-action="chapter-' + (i + 1) + '"' +
    (i + 1 === n ? ' aria-current="step"' : '') + '><span>0' + (i + 1) + '</span><span>' +
    label + '</span>' + icon('next') + '</button>').join('');
  one('#privacy span').textContent = t('Fictional data. Nothing is uploaded.', 'Данные вымышлены. Ничего не отправляется.');
  one('#descriptor').textContent = narrow.matches ? t('Demo', 'Демо') : t('Interactive demo', 'Интерактивное демо');
  one('#lang span').textContent = t('Русский', 'English');
  one('#lang').lang = t('ru', 'en');
  one('#reset span').textContent = t('Restart', 'Сначала');
}

function nav() {
  const labels = [[today(), 'today', 'sun'], [timeline(), 'timeline', 'list'],
    [t('Care', 'Забота'), 'care', 'calendar'], [settings(), 'settings', 'prefs']];
  return '<nav class="appnav" aria-label="' + t('Journal', 'Дневник') + '">' +
    labels.map(([name, key, glyph]) => '<button data-action="' + key + '"' +
      (state.screen === key ? ' aria-current="page"' : '') + '>' + icon(glyph) + esc(name) + '</button>').join('') + '</nav>';
}

function composer() {
  const linked = state.screen === 'file';
  const hint = linked ? questionLabel() : ask();
  const text = linked ? state.question : state.draft;
  const clip = state.clip;
  const chip = linked ? action('detach', icon('paper') + esc(filename()) + icon('close'), 'tip wide',
    t('Remove sample document', 'Отвязать документ')) : '';
  const receipt = state.receipt ? '<div class="status"><span>' + esc(state.receipt) + '</span>' +
    (state.undo ? action('undo', t('Undo', 'Отменить')) : ic('clear', 'close', t('Close', 'Закрыть'))) + '</div>' : '';
  const mic = linked ? ic('say-question', 'talk', t('Use the sample question', 'Вставить пример вопроса')) :
    ic('voice', 'talk', t('Try a recorded sample · no microphone access', 'Пример голосовой записи · без микрофона'));
  const recording = clip && !linked && state.screen !== 'voice' ?
    row('voice-review', 'play', t('Resume voice draft', 'К голосовому черновику')) : '';
  return '<div class="dock">' + receipt + chip + recording + '<div class="compose">' +
    ic('attach', 'attach', t('Attach the sample PDF', 'Прикрепить пример PDF')) +
    '<textarea id="draft" autocomplete="off" autocorrect="off" spellcheck="false" maxlength="320" rows="1" aria-label="' +
    hint + '" placeholder="' + hint + '">' + esc(text) + '</textarea>' + mic +
    action('send', icon('send'), 'icon send', t('Send', 'Отправить')) + '</div></div>';
}

function entryRow(entry) {
  if (entry.file) return row('entry-' + entry.id, 'paper', entry.text, filename());
  return row('entry-' + entry.id, entry.clip ? 'talk' : 'book', entry.text, day() + ' · ' + talk());
}

function header(title) {
  return '<div class="phone-head">' + ic('back', 'return', t('Back', 'Назад')) +
    '<div class="phone-brand">' + esc(title) + '</div></div>';
}

function home() {
  const top = '<div class="phone-head"><span class="phone-brand">' + t('Tiho', 'Тихо') +
      '</span><div class="right">' + ic('conversation','book',talk()) +
      ic('library','paper',t('Documents','Документы')) + ic('meals','diet',t('My meals','Мои блюда')) +
      ic('camera','camera',t('Meal photo example','Пример фото блюда')) + '</div></div>';
  let body = eyebrow(t('Sunday, December 13', 'Воскресенье, 13 декабря')) + '<h2>' + today() + '</h2>' +
      '<img class="lake' + (canOffer() || state.alert ? ' supporting' : '') + '" src="' + media.lake + '" alt=""><div class="trim">';
  if (state.alert) {
    body += eyebrow(reminder()) + '<h3>' + esc(state.alert.title) + '</h3>' +
      small(when()) + action('time', t('Open reminder', 'Открыть напоминание'), 'primary');
  } else if (canOffer()) {
    body += '<p class="mild">' + source() + '</p><h3>' + suggestion() + '</h3>' +
      row('source', 'book', state.intention.text) + action('time', timeChoice(), 'primary') +
      '<div class="together">' + action('why', evidence()) + action('dismiss', t('Dismiss', 'Скрыть')) +
      ic('pause','clock',t('Pause until tomorrow', 'Пауза до завтра')) + '</div>';
  } else if (state.entries.length || state.file) {
    body += eyebrow(t('Changes in the last 7 days', 'Изменения за 7 дней')) +
      state.entries.slice(0, 2).map(entryRow).join('') + (state.file ? row('attach','paper',filename()) : '');
    if (state.intention && !state.hints) body += row('enable','clock',enable());
  } else {
    body += '<h3>' + t('What would you like to remember?', 'Что хотите запомнить?') + '</h3>' +
      '<p class="muted">' + t('Type below or tap the microphone.', 'Напишите внизу или нажмите на микрофон.') + '</p>';
  }
  return top + '<div class="sheet">' + body + '</div></div>';
}

const when = () => t('December 14', '14 декабря') + ' · ' + state.alert.time;
const play = () => row('play', audio.paused ? 'play' : 'pause', audio.paused ?
    t('Play sample recording', 'Прослушать пример') : t('Pause', 'Пауза'));
function conversation() {
  if (state.screen === 'voice') return header(t('Voice note', 'Голосовая заметка')) +
    '<div class="sheet spaced">' + eyebrow(t('Sample recording', 'Пример записи')) + play() +
    '<h3>' + t('Voice draft', 'Черновик записи') + '</h3>' +
    small(t('Edit the words below before sending. This is prerecorded. Your mic is off.',
      'Проверьте текст внизу. Голос записан заранее. Микрофон выключен.')) +
    row('drop-voice', 'close', t('Cancel sample', 'Отменить пример')) + '</div>';
  const entry = state.selected;
  let text = '';
  if (!entry) {
    text = '<h3>' + t('What’s on your mind?', 'О чём вы думаете?') + '</h3>' +
      small(t('Send the sample note or try the microphone.', 'Отправьте пример или нажмите на микрофон.'));
  } else {
    text = eyebrow(day() + ' · ' + t('Note','Заметка')) + '<p class="answer">' + esc(entry.text) + '</p>';
    if (entry.clip) text += play();
    if (entry === state.intention && !state.alert && !state.hints) text += row('enable', 'clock', enable());
    if (entry === state.intention && canOffer()) text += row('today', 'clock', suggestion());
    if (entry === state.intention && state.alert) text += row('time','clock',state.alert.title, when());
    text += row('timeline', 'list', t('Full timeline', 'Вся лента'));
  }
  return header(talk()) + '<div class="sheet spaced">' + text +
    row('attach', 'attach', t('Attach the sample PDF', 'Прикрепить пример PDF')) + '</div>';
}

function documentView() {
  const m = state.turn;
  const title = '<p class="mild">' + t('Review ready', 'Разбор готов') + '</p><h3>' + filename() + '</h3>' +
    small(t('PDF · December 13 · read 2 of 2 pages', 'PDF · 13 декабря · прочитано 2 из 2 стр.'));
  let body;
  if (m) {
    body = '<p class="sentence">' + esc(m.text) + '</p>';
    body += m.page ? eyebrow(t('From this document', 'Из текста документа')) +
      '<p class="answer">' + quote(m.page) + '</p>' + pageAction(m.page) :
      '<p>' + t('No match in the sample. Try a question below.', 'Совпадения в примере нет. Выберите вопрос ниже.') + '</p>';
    if (m.page !== 2) body += row('bring', 'write', bring());
    if (m.page !== 1) body += row('meet', 'write', meet());
  } else {
    body = row('bring', 'write', bring()) + row('meet', 'write', meet()) +
      '<div class="trim">' + eyebrow(t('Excerpt · page 1', 'Фрагмент · стр. 1')) +
      '<p>' + t('Enter from the riverside. Turn right on the ground floor.',
        'Вход со стороны набережной. На первом этаже поверните направо.') + '</p>' + pageAction(1) + '</div>';
  }
  return header(talk()) + '<div class="sheet spaced">' + title + body + '</div>';
}

function reader() {
  const p = state.page;
  const turn = (actionName, label, cls, disabled) =>
      '<button class="icon ' + cls + '" aria-label="' + label + '" data-action="' + actionName + '"' +
      (disabled ? ' disabled' : '') + '>' + icon('arrow') + '</button>';
  return header(t('Original · PDF', 'Оригинал · PDF')) + '<div class="reader">' +
    action('zoom', realPage(p), 'zoom', t('Enlarge page ', 'Увеличить страницу ') + p) +
    '<div class="together">' + turn('page-1', t('Previous page', 'Предыдущая страница'), 'prev', p === 1) +
    '<strong>' + pageName(p) + '</strong>' + turn('page-2', t('Next page', 'Следующая страница'), '', p === 2) + '</div></div>';
}

function subpage() {
  let label, body;
  if (state.screen === 'timeline') {
    label = timeline();
    body = state.alert ? row('time', 'clock', state.alert.title, when() + ' · ' + reminder()) : '';
    body += state.entries.map(entryRow).join('');
    if (state.file) body += row('attach', 'paper', filename(), day());
    if (!body) body = small(t('Send your first note to see it here.', 'Здесь появится первая отправленная запись.')) +
      row('chapter-1', 'write', chapters()[0]);
  } else if (state.screen === 'care') {
    label = t('Care', 'Забота');
    body = (state.alert ? row('time', 'clock', state.alert.title, when()) : '') +
      row('attach', 'paper', filename(), t('Sample document · 2 pages', 'Пример документа · 2 страницы'));
  } else {
    label = settings();
    body = row('lang', 'globe', t('Language · English','Язык · Русский')) +
      row('toggle','clock',t('Reminder suggestions','Подсказки о напоминаниях'),
        state.hints ? t('On', 'Включены') : t('Off', 'Выключены')) +
      row('reset', 'again', t('Restart demo', 'Начать сначала')) +
      small(t('Fictional files and synthetic audio by ElevenLabs. No account or device permissions. Reload to clear your changes.',
        'Файлы вымышлены. Голос создан с помощью ElevenLabs. Регистрация и разрешения не нужны. Перезагрузка очищает изменения.'));
  }
  return '<div class="phone-head"><div class="phone-brand">' + label + '</div></div><div class="sheet spaced">' + body + '</div>';
}

function showDetail(title, body, close = true) {
  dialog.className = close ? 'spaced' : '';
  dialog.innerHTML = '<h2 id="detail-title">' + esc(title) + '</h2>' + body +
    (close ? action('close', t('Close','Закрыть'), 'outline') : '');
  if (!dialog.open) dialog.showModal();
}

function chooseTime() {
  if (!state.intention) return;
  const alert = state.alert || { title: booking(), time: '09:00' };
  showDetail(reminder(), '<p>' + esc(state.intention.text) + '</p>' +
    '<label>' + t('Title','Название') + '<input id="subject" autocomplete="off" maxlength="80" value="' + esc(alert.title) + '"></label>' +
    '<label>' + t('Tomorrow · December 14','Завтра · 14 декабря') +
    '<input required id="time" type="time" value="' + esc(alert.time) + '"></label>' +
    small(t('Demo only. No notification will be scheduled.', 'Это демо. Настоящего уведомления не будет.')) +
    '<div class="actions">' + action('close', t('Cancel','Отмена'), 'outline') +
    action('save', t('Save','Сохранить'), 'primary') + '</div>' +
    (state.alert ? row('remove-time','close',t('Remove reminder','Удалить напоминание')) : ''), false);
}

function sizeComposer() {
  const field = one('#draft');
  if (!field) return;
  const empty = !field.value.trim() && (inFile() || !state.clip);
  one('.send').disabled = empty;
  one('#next').disabled = one('#next').dataset.action === 'send' && empty;
  field.style.height = '1px';
  field.style.height = field.scrollHeight + 'px';
}

function render() {
  document.documentElement.lang = lang;
  document.title = t('Tiho · Interactive demo', 'Тихо · Интерактивное демо');
  renderGuide();
  const screen = state.screen;
  const top = screen === 'today' ? home() :
    ['note','voice'].includes(screen) ? conversation() :
    screen === 'file' ? documentView() : screen === 'original' ? reader() : subpage();
  demo.setAttribute('aria-label', t('Sample journal','Демонстрационный дневник'));
  demo.innerHTML = top + (screen === 'original' ? '' : composer()) +
    (['today','timeline','care','settings'].includes(screen) ? nav() : '');
  sizeComposer();
  one('#live').textContent = state.receipt || (screen === 'original' ? pageName(state.page) : one('#title').textContent);
}
function move(screen, receipt = '', undo = null) {
  audio.pause();
  if (dialog.open) dialog.close();
  state.screen = screen;
  state.receipt = receipt;
  state.undo = undo;
  render();
  if (narrow.matches && (demo.getBoundingClientRect().top < -8 || demo.getBoundingClientRect().top > innerHeight * .6)) {
    one('.progress').scrollIntoView({block:'start'});
  }
}
function sampleVoice() {
  const clip = state.screen === 'voice' ? state.clip : state.selected?.clip;
  if (!clip) return;
  if (!audio.paused) { audio.pause(); return; }
  if (audio.dataset.language !== clip) {
    audio.src = media[clip][0];
    audio.dataset.language = clip;
  }
  audio.play().catch(error => {
    if (error.name !== 'AbortError') showDetail(t('Audio unavailable','Звук недоступен'),
      small(t('The sample transcript is still available.', 'Текст примера доступен в поле ввода.')));
  });
}
function playLabel() {
  const button = demo.querySelector('[data-action="play"]');
  if (button) button.innerHTML = icon(audio.paused ? 'play' : 'pause') + '<span>' +
      (audio.paused ? t('Play sample recording','Прослушать пример') : t('Pause','Пауза')) + '</span>' + icon('arrow');
}
['play', 'pause', 'ended'].forEach(name => audio.addEventListener(name, playLabel));

function send() {
  const file = state.screen === 'file';
  const words = (file ? state.question : state.draft).trim();
  if (!words && (file || !state.clip)) return;
  const prior = {...state};
  const entry = {id: state.entries.length, text: words || t('Voice note','Голосовая заметка'),
    clip: file ? null : state.clip, file};
  state.entries = [entry, ...state.entries];
  if (file) {
    // This small demo answers exactly two sample questions. No inferred or generated replies.
    const query = words.toLowerCase().replace(/[?!.]+$/, '').trim();
    entry.page = ['what should i bring', 'what to bring', 'что взять с собой', 'что принести'].includes(query) ? 2 :
      ['where do we meet', 'where to meet', 'где встречаемся', 'где встреча'].includes(query) ? 1 : 0;
    state.turn = entry;
    state.question = '';
  } else {
    state.selected = entry;
    if (isPlan(words) && !state.alert) {
      state.intention = entry;
      state.dismissed = false;
    }
    state.draft = '';
    state.clip = null;
    state.voiceOrigin = '';
  }
  move(file ? 'file' : 'note', t('Saved in the demo', 'Сохранено в демо'), () => { state = prior; });
}
function openSample() {
  if (!inFile()) state.returnTo = state.screen;
  state.file = true;
  if (!state.turn && !state.question) state.question = bring();
  move('file');
}
function language() {
  const was = { example: state.draft === goal(), ask: state.question === bring(), meet: state.question === meet() };
  lang = t('ru', 'en');
  if (was.example && !state.clip) state.draft = goal();
  if (was.ask) state.question = bring();
  if (was.meet) state.question = meet();
  move(state.screen);
}
function setGoal() {
  if (!state.intention) {
    state.intention = {id: state.entries.length, text: goal(), file: false};
    state.entries = [state.intention, ...state.entries];
    if (state.draft === goal() && !state.clip) state.draft = '';
  }
  state.hints = true;
  state.paused = false;
  state.dismissed = false;
  move('today');
}
function handle(id) {
  if (id.startsWith('entry-')) {
    const chosen = state.entries.find(e => e.id === Number(id.slice(6)));
    if (!chosen) return;
    if (chosen.file) { state.turn = chosen; openSample(); }
    else { state.selected = chosen; move('note'); }
    return;
  }
  const cancel = () => {
    state.draft = state.voiceOrigin || '';
    state.clip = null;
    move(state.voiceStart || 'today');
  };
  switch (id) {
    case 'lang': language(); break;
    case 'reset':
      state = initial(); audio.removeAttribute('src'); delete audio.dataset.language;
      move('today'); scrollTo(0,0); break;
    case 'chapter-1':
      if (!state.draft && !state.clip) state.draft = goal();
      if (state.intention || state.alert) { state.selected = null; move('note'); }
      else move('today');
      break;
    case 'enable': case 'chapter-2': setGoal(); break;
    case 'chapter-3': case 'attach': openSample(); break;
    case 'timeline': case 'care': case 'today': case 'settings': move(id); break;
    case 'conversation': state.selected = state.entries.find(e => !e.file) || null; move('note'); break;
    case 'library': showDetail(t('Documents','Документы'), row('attach','paper',filename(),t('Sample · 2 pages','Пример · 2 страницы'))); break;
    case 'camera': case 'meals':
      showDetail(t('My meals','Мои блюда'), small(t('The Android app can save a meal from a photo. This demo leaves your camera off. Try a sample lunch note instead.',
        'В приложении можно сохранить блюдо по фотографии. Камера в демо выключена. Попробуйте записать обед текстом.')) +
        action('lunch', t('Try a lunch note','Пример заметки об обеде'), 'primary wide'));
      break;
    case 'lunch': {
      const before = {...state};
      const meal = {id:state.entries.length, text:t('Lunch in the park.', 'Обед в парке.')};
      state.entries = [meal, ...state.entries];
      state.selected = meal;
      move('note', t('Sample note added','Пример добавлен'), () => { state = before; });
      break;
    }
    case 'send': send(); break;
    case 'voice':
      if (!state.clip) {
        state.voiceStart = state.screen;
        state.voiceOrigin = state.draft;
        state.draft = goal(); state.clip = lang;
      }
      move('voice'); sampleVoice(); break;
    case 'voice-review': move('voice'); break;
    case 'play': sampleVoice(); break;
    case 'drop-voice': cancel(); break;
    case 'toggle': state.hints = !state.hints; state.paused = state.dismissed = false; move('settings'); break;
    case 'why':
      showDetail(evidence(), '<p>' + t('You mentioned a plan. There’s no reminder linked to this note in the demo. You may already have done it.',
        'Вы упомянули план. В демо нет связанного с ним напоминания. Возможно, вы уже всё сделали.') +
        '</p>' + row('source','book',state.intention.text,source())); break;
    case 'source': state.selected = state.intention; move('note'); break;
    case 'time': chooseTime(); break;
    case 'save': {
      const time = one('#time');
      if (!time.reportValidity()) break;
      const before = state.alert;
      state.alert = {time: time.value, title: one('#subject').value.trim() || booking()};
      move('today', t('Demo reminder saved', 'Напоминание сохранено в демо'), () => { state.alert = before; });
      break;
    }
    case 'remove-time': state.alert = null; move('today'); break;
    case 'dismiss': case 'pause': {
      const key = id === 'dismiss' ? 'dismissed' : 'paused';
      state[key] = true;
      move('today', id === 'dismiss' ? t('Suggestion dismissed','Подсказка скрыта') : t('Paused until tomorrow','Пауза до завтра'),
        () => { state[key] = false; }); break;
    }
    case 'undo': {
      const undo = state.undo;
      if (undo) { state.undo = null; undo(); move(state.screen); }
      break;
    }
    case 'clear': move(state.screen); break;
    case 'bring': case 'meet': state.question = id === 'bring' ? bring() : meet(); send(); break;
    case 'say-question': state.question = bring(); state.turn = null; render(); one('#draft').focus(); break;
    case 'page-1': case 'page-2': state.page = Number(id.slice(-1)); move('original'); break;
    case 'zoom':
      showDetail(pageName(state.page), realPage(state.page)); dialog.classList.add('picture'); break;
    case 'return-file': move('file'); break;
    case 'close': dialog.close(); break;
    case 'detach': case 'back':
      if (state.screen === 'original') move('file');
      else if (state.screen === 'file') move(state.returnTo);
      else move('today');
      break;
  }
}

document.addEventListener('click', e => {
  const button = e.target.closest('[data-action]');
  if (!button || button.disabled) return;
  const keyboard = e.detail === 0;
  const id = button.dataset.action;
  handle(id);
  if (keyboard && !dialog.open && !button.isConnected && document.activeElement === document.body) {
    one('#title').focus({preventScroll:true});
  }
});
document.addEventListener('input', e => {
  if (e.target.id !== 'draft') return;
  if (inFile()) state.question = e.target.value;
  else state.draft = e.target.value;
  sizeComposer();
});
document.addEventListener('keydown', e => {
  if (e.isComposing || dialog.open) return;
  if (e.key === 'Enter' && !e.shiftKey && e.target.id === 'draft') { e.preventDefault(); send(); }
  if (e.key === 'Escape' && ['note','voice','file','original'].includes(state.screen)) handle('back');
});
window.addEventListener('resize', sizeComposer);
narrow.addEventListener('change', renderGuide);
render();
