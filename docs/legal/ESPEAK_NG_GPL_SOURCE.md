# Sources correspondantes — espeak-ng dans InkTone

InkTone distribue `espeak-ng` avec sherpa-onnx pour phonétiser les voix Piper.
Ce document identifie les sources de la version utilisée et explique comment
reconstruire l'AAR non versionné `app/libs/sherpa-onnx-1.13.4.aar`.

## Licence

`espeak-ng` et les dossiers `espeak-ng-data/` livrés avec les voix Piper sont
sous **GPL-3.0-or-later**. Le texte complet de la licence est inclus dans
l'application (`core/ui/src/main/res/raw/gpl_3_0.txt`) et accessible hors ligne
depuis À propos → Licences. Il est également disponible sur le site GNU :
[GPL version 3](https://www.gnu.org/licenses/gpl-3.0.html).

## Sources correspondant à l'AAR distribué

Les liens ci-dessous épinglent les mêmes révisions que le build sherpa-onnx
`v1.13.4` :

| Composant | Révision source | Licence |
|---|---|---|
| InkTone | tag [`v1.1.1`](https://github.com/issa14/InkTone/tree/v1.1.1) | MIT |
| sherpa-onnx et son intégration Android | commit [`142807252687d81b40d6315f23470a1512a00de3`](https://github.com/k2-fsa/sherpa-onnx/tree/142807252687d81b40d6315f23470a1512a00de3), tag `v1.13.4` | Apache-2.0 |
| espeak-ng | commit [`ed530aa113046142eb5115cf2fc9157854d0ffe1`](https://github.com/csukuangfj/espeak-ng/tree/ed530aa113046142eb5115cf2fc9157854d0ffe1), épinglé par `cmake/espeak-ng-for-piper.cmake` | GPL-3.0-or-later |
| piper-phonemize | commit [`f3ff95afc03640bc1399e113e83361192a2fafb4`](https://github.com/csukuangfj/piper-phonemize/tree/f3ff95afc03640bc1399e113e83361192a2fafb4), épinglé par `cmake/piper-phonemize.cmake` | MIT |

Les deux fichiers CMake épinglent aussi les empreintes SHA-256 des archives
sources eSpeak-ng et piper-phonemize. Les modèles Piper téléchargés par
l'application contiennent `espeak-ng-data/` provenant de cette chaîne.

## Reconstruire l'AAR

La recette suit le [`README.md` de l'AAR Android sherpa-onnx à `v1.13.4`](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.4/android/SherpaOnnxAar/README.md).
L'archive Android officielle contient les bibliothèques JNI précompilées ;
les sources correspondantes et les révisions des dépendances GPL sont listées
ci-dessus.

```bash
git clone https://github.com/k2-fsa/sherpa-onnx.git
cd sherpa-onnx
git checkout 142807252687d81b40d6315f23470a1512a00de3
curl -fL -o sherpa-onnx-v1.13.4-android.tar.bz2 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.4/sherpa-onnx-v1.13.4-android.tar.bz2
echo '7983fc3de23f6e64148f2fb05fa94a2efaa8c0516cc1573383dc5c7d4d2a43b0  sherpa-onnx-v1.13.4-android.tar.bz2' | sha256sum -c -
tar xvf sherpa-onnx-v1.13.4-android.tar.bz2

cp -v jniLibs/arm64-v8a/* android/SherpaOnnxAar/sherpa_onnx/src/main/jniLibs/arm64-v8a/
cp -v jniLibs/armeabi-v7a/* android/SherpaOnnxAar/sherpa_onnx/src/main/jniLibs/armeabi-v7a/
cp -v jniLibs/x86/* android/SherpaOnnxAar/sherpa_onnx/src/main/jniLibs/x86/
cp -v jniLibs/x86_64/* android/SherpaOnnxAar/sherpa_onnx/src/main/jniLibs/x86_64/

cd android/SherpaOnnxAar
./gradlew :sherpa_onnx:assembleRelease
cp sherpa_onnx/build/outputs/aar/sherpa_onnx-release.aar ../../sherpa-onnx-1.13.4.aar
```

Pour compiler InkTone, placer ensuite cet AAR dans
`app/libs/sherpa-onnx-1.13.4.aar`.
