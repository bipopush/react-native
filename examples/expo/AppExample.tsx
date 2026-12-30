import { BipoUpdate, getInfo, isNativeAvailable, sync, type NativeInfo } from '@bipopush/react-native';
import { useEffect, useState } from 'react';
import { Image, Pressable, StatusBar, StyleSheet, Text, View } from 'react-native';

import { t } from './texts';

/** The screen of the example app. To update it, change only App.tsx. */
export function AppExample({ color }: { color: string }) {
  const [info, setInfo] = useState<NativeInfo | null>();
  const [note, setNote] = useState('');

  useEffect(() => {
    getInfo().then(setInfo, () => setInfo(null));
  }, []);
  const version = info?.currentVersion;

  async function run(action: () => Promise<unknown>) {
    if (!isNativeAvailable()) return setNote(t.expoGo);
    setNote(t.checking);
    await action().then(
      (message) => setNote(typeof message === 'string' ? message : ''),
      (error: Error) => setNote(error.message),
    );
  }

  async function restart() {
    const { status } = await sync({ applyImmediately: true });
    if (status === 'up_to_date') return t.upToDate;
  }

  return (
    <View style={[styles.screen, { backgroundColor: color }]}>
      <StatusBar barStyle="dark-content" />
      {info !== undefined && (
        <>
          <View style={styles.middle}>
            <Image source={require('./assets/bear.png')} />
            <Text style={styles.title}>{t.hello(version ? `v${version}` : info ? t.store(info.appVersion) : 'Expo Go')}</Text>
            <Text style={styles.text}>{note || (version ? t.installed : t.none)}</Text>
          </View>
          <View style={styles.tip}>
            <Text style={styles.tipTitle}>{version ? t.rollback : t.first}</Text>
            <Text style={styles.tipText}>{version ? t.rollbackTip(version) : t.firstTip}</Text>
          </View>
          <Pressable style={styles.button} accessibilityRole="button" onPress={() => run(BipoUpdate.check)}>
            <Text style={styles.buttonText}>{t.check}</Text>
          </Pressable>
          <Pressable style={styles.link} accessibilityRole="button" onPress={() => run(restart)}>
            <Text style={styles.linkText}>{t.restart}</Text>
          </Pressable>
        </>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, padding: 24, paddingBottom: 48 },
  middle: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  title: { marginTop: 32, fontSize: 32, fontWeight: '700', letterSpacing: -1, textAlign: 'center', color: '#0a0a0a' },
  text: { marginTop: 12, fontSize: 16, textAlign: 'center', color: '#0a0a0a99' },
  tip: { marginBottom: 16, padding: 16, borderRadius: 16, backgroundColor: '#0a0a0a0f' },
  tipTitle: { fontSize: 14, fontWeight: '600', color: '#0a0a0a' },
  tipText: { marginTop: 4, fontSize: 14, lineHeight: 20, color: '#0a0a0a99' },
  button: { height: 50, borderRadius: 25, alignItems: 'center', justifyContent: 'center', backgroundColor: '#0a0a0a' },
  buttonText: { fontSize: 16, fontWeight: '600', color: '#ffffff' },
  link: { height: 48, alignItems: 'center', justifyContent: 'center' },
  linkText: { fontSize: 14, fontWeight: '500', color: '#0a0a0a99' },
});
