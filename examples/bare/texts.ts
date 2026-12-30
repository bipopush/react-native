import { Platform, Settings } from 'react-native';

const en = {
  hello: (version: string) => `Hello from ${version}`,
  store: (version: string) => `version ${version}`,
  installed: 'Updated without the app store.',
  none: 'No update installed.',
  checking: 'Checking…',
  upToDate: 'Nothing new to install.',
  expoGo: "Expo Go can't install updates. Use a release build.",
  first: 'Your first update',
  firstTip: 'Change the color in App.tsx, run npx bipopush release, then check for the update.',
  rollback: "Let's try rollback",
  rollbackTip: (version: number) => `Disable v${version} in the dashboard, then restart the app.`,
  check: 'Check for update',
  restart: 'Restart app',
};

const pt: typeof en = {
  hello: (version) => `Olá da ${version}`,
  store: (version) => `versão ${version}`,
  installed: 'Atualizado sem passar pela loja.',
  none: 'Sem atualização instalada.',
  checking: 'Verificando…',
  upToDate: 'Nada novo para instalar.',
  expoGo: 'O Expo Go não instala atualizações. Use um build de release.',
  first: 'Sua primeira atualização',
  firstTip: 'Mude a cor no App.tsx, rode npx bipopush release e verifique a atualização.',
  rollback: 'Vamos tentar o rollback',
  rollbackTip: (version) => `Desative a v${version} no painel e reinicie o app.`,
  check: 'Verificar atualização',
  restart: 'Reiniciar app',
};

const language: string = (Platform.OS === 'ios' && Settings.get('AppleLanguages')?.[0]) || Intl.DateTimeFormat().resolvedOptions().locale;

/** The device's language, like the update sheet: Portuguese or English. */
export const t = language.startsWith('pt') ? pt : en;
