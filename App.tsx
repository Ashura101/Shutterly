import React, { useState } from 'react';
import { StatusBar, StyleSheet, View } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { CameraScreen } from './src/features/camera';
import { GuidedScreen } from './src/features/guided';
import { AppModeSwitcher, type AppMode } from './src/shared';

function App(): React.JSX.Element {
  const [mode, setMode] = useState<AppMode>('CAMERA');

  return (
    <SafeAreaProvider>
      <StatusBar barStyle="light-content" />
      <View style={styles.root}>
        {mode === 'GUIDED' ? <GuidedScreen /> : <CameraScreen />}
        <AppModeSwitcher mode={mode} onSelectMode={setMode} />
      </View>
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
    backgroundColor: '#000000',
  },
});

export default App;
