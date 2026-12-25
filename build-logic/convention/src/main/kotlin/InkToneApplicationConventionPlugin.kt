import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import java.util.Properties

/**
 * Module `app` uniquement : point d'entrée (Application, navigation, DI,
 * splash — §12.3), aucune logique métier. Dépend de tous les modules
 * `feature`, ainsi que de `data` et `infrastructure`, pour assembler le
 * graphe de DI (§12.4).
 */
class InkToneApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")
            pluginManager.apply("org.jetbrains.kotlin.android")
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
            pluginManager.apply("com.google.dagger.hilt.android")
            pluginManager.apply("com.google.devtools.ksp")
            pluginManager.apply("inktone.architecture.check")

            extensions.configure<ApplicationExtension> {
                namespace = "com.inktone.app"
                compileSdk = 36

                // Audit de consolidation v1.0.0 (AUDIT_CONSOLIDATION_V1.md) :
                // versionName aligne sur la release. versionCode incremente a
                // chaque artifact distribue (v1.0.0-beta.1 = 1, publiee sur
                // GitHub Releases le 2026-08-23) — jamais reutilise, meme hors
                // Play Store, pour que les mises a jour restent ordonnees.
                defaultConfig {
                    applicationId = "com.inktone.app"
                    minSdk = 26
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                    // targetSdk 36 : exigence Play (nouvelles soumissions,
                    // echeance du 31 aout 2026) — releve depuis 35. La
                    // bascule edge-to-edge (Android 15, ci-dessous) reste
                    // valable sans changement sur Android 16.
                    // — Android 15 impose l'edge-to-edge et rend
                    // `window.statusBarColor`/`navigationBarColor` sans effet.
                    // L'app ne les utilise plus : `MainActivity` appelle
                    // `enableEdgeToEdge()`, les barres système sont
                    // transparentes et leur couleur vient du contenu dessiné
                    // derrière (voir `SystemBarIconsEffect`).
                    targetSdk = 36
                    versionCode = 7
                    versionName = "1.1.3"
                }

                // ── Signature release (audit v1.0.0) ────────────────────────────
                // Aucune config de signature n'existait : `assembleRelease`
                // produisait un APK/AAB non signable. Lecture conditionnelle de
                // `keystore.properties` (gitignore, absent par defaut pour
                // quiconque clone le depot) : sans le fichier, la release
                // reste NON signee mais `./gradlew build` reste vert en CI.
                // Ne jamais committer les secrets ; ne jamais afficher leurs
                // valeurs (CLAUDE.md).
                // ADR-035 : `complete` embarque Edge TTS (API Microsoft non officielle) ; `play`,
                // la variante publiée sur le Play Store, ne le compile pas du tout.
                flavorDimensions += DISTRIBUTION
                productFlavors {
                    create("complete") {
                        dimension = DISTRIBUTION
                        isDefault = true
                    }
                    create("play") { dimension = DISTRIBUTION }
                }

                val keystoreProperties = Properties().apply {
                    val file = rootProject.file("keystore.properties")
                    if (file.exists()) file.inputStream().use { load(it) }
                }
                val releaseSigningConfigured =
                    keystoreProperties.getProperty("storeFile") != null &&
                    keystoreProperties.getProperty("storePassword") != null &&
                    keystoreProperties.getProperty("keyAlias") != null &&
                    keystoreProperties.getProperty("keyPassword") != null

                if (releaseSigningConfigured) {
                    signingConfigs {
                        create("release") {
                            storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                            storePassword = keystoreProperties.getProperty("storePassword")
                            keyAlias = keystoreProperties.getProperty("keyAlias")
                            keyPassword = keystoreProperties.getProperty("keyPassword")
                        }
                    }
                }

                buildTypes {
                    getByName("release") {
                        // AUDIT_REACTIVITE_UX.md §3.2 : R8 active. La
                        // justification d'origine du report (« AAB 196 Mo »)
                        // ne tient plus — taille reglee par `abiFilters
                        // arm64-v8a` (AAB ~30 Mo). Restent ~40 Mo de
                        // classes*.dex non optimisees, payees au demarrage a
                        // froid et cumulees avec §3.1 (Baseline Profile).
                        //
                        // Regles de conservation (JNI sherpa-onnx/onnxruntime,
                        // kotlinx.serialization de Readium) dans
                        // app/proguard-rules.pro. La validation sur appareil du
                        // parcours import -> lecture -> TTS neuronal est
                        // OBLIGATOIRE : les tests JVM ne verraient pas une
                        // panne JNI ni de deserialisation.
                        isMinifyEnabled = true
                        isShrinkResources = true
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro",
                        )
                        if (releaseSigningConfigured) {
                            signingConfig = signingConfigs.getByName("release")
                        }
                    }
                    // P3 (plan polissage Pareto) — build type non debuggable
                    // pour des mesures macrobenchmark fiables. Le module
                    // `benchmark` (com.android.test) ciblait jusqu'ici le type
                    // `debug` (debogable) en masquant le refus de
                    // androidx.benchmark par suppressErrors=DEBUGGABLE : les
                    // chiffres de demarrage etaient donc non representatifs.
                    // matchingFallbacks vers release : les modules bibliotheque
                    // n'exposent que debug/release.
                    //
                    // Signé avec la clé DEBUG, jamais la clé release : même
                    // applicationId et même signature que la version debug
                    // installée, il s'installe par-dessus comme une MISE À
                    // JOUR — bibliothèque, positions et préférences conservées
                    // — pour mesurer la fluidité sur les vraies données de
                    // l'appareil (scripts/measure-reader-frames.sh). Signé avec
                    // la clé release, il exigeait de désinstaller l'app, donc
                    // d'effacer ces données. Sans effet sur la génération du
                    // profil de base, qui ne dépend pas de la signature.
                    // Conséquence assumée : la connexion Google Drive (client
                    // OAuth release, lié à l'empreinte de la clé release) n'y
                    // fonctionne pas — sans objet pour une mesure.
                    create("benchmark") {
                        isDebuggable = false
                        matchingFallbacks += listOf("release")
                        signingConfig = signingConfigs.getByName("debug")
                        // Lot Interface anglaise : en-XA révèle tout texte resté en dur.
                        isPseudoLocalesEnabled = true
                    }
                    getByName("debug") { isPseudoLocalesEnabled = true }
                }

                // Lot Interface anglaise : la liste des langues de l'app (réglage
                // « Langue de l'application » d'Android 13) suit les dossiers values-xx/.
                androidResources { generateLocaleConfig = true }

                // Une chaîne sans traduction, ou sans valeur par défaut (anglais), fait
                // planter l'app dans la langue où elle manque : jamais un simple avertissement.
                lint {
                    checkDependencies = true
                    error += setOf("MissingTranslation", "MissingDefaultResource", "ExtraTranslation")
                }

                // buildConfig : expose BuildConfig.VERSION_NAME, lu par
                // BackupViewModel (estampille de l'export de sauvegarde) et par
                // l'ecran A propos (InkToneNavHost).
                //
                // Ce n'est plus BuildConfig.DEBUG qui le justifie : le
                // scaffolding de marche a blanc (BootstrapAndOpenFixture) qu'il
                // gardait a ete retire au Lot 10, et plus aucun code de `app`
                // ne lit DEBUG.
                buildFeatures { compose = true; buildConfig = true }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
            extensions.configure<KotlinAndroidProjectExtension> {
                compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
            }

            // AUDIT_REACTIVITE_UX.md §6.2 : les modèles du domaine vivent dans
            // un module JVM pur, inconnus du compilateur Compose → déclarés
            // stables (compose-stability.conf à la racine) pour autoriser le
            // saut de recomposition. Rapports du compilateur activés à la
            // demande (coût de génération) : -Pinktone.composeCompilerReports=true.
            extensions.configure<ComposeCompilerGradlePluginExtension> {
                stabilityConfigurationFile.set(rootProject.file("compose-stability.conf"))
                if (rootProject.findProperty("inktone.composeCompilerReports") == "true") {
                    val reportsDir = layout.buildDirectory.dir("reports/compose_compiler")
                    reportsDestination.set(reportsDir)
                    metricsDestination.set(reportsDir)
                }
            }

            dependencies {
                listOf(
                    "feature:library", "feature:reader", "feature:player",
                    "feature:search", "feature:import", "feature:settings",
                    "feature:statistics", "feature:onboarding", "feature:sync",
                    "feature:opds",
                    "data",
                    "infrastructure:database", "infrastructure:storage",
                    "infrastructure:parser", "infrastructure:tts",
                    "infrastructure:media", "infrastructure:worker",
                    "infrastructure:sync",
                    "infrastructure:opds",
                    "core:designsystem", "core:ui", "core:common",
                ).forEach { add("implementation", project(":$it")) }
                add("completeImplementation", project(":infrastructure:tts-edge"))
                add("completeImplementation", project(":infrastructure:app-update"))

                add("implementation", "com.google.dagger:hilt-android:2.52")
                add("ksp", "com.google.dagger:hilt-android-compiler:2.52")
                add("implementation", platform("androidx.compose:compose-bom:2024.09.02"))
                // C.5 — surcharge animation 1.8.0 pour SharedTransition (sharedElement/rememberSharedContentState)
                add("implementation", "androidx.compose.animation:animation:1.8.0")
                add("implementation", "androidx.compose.animation:animation-core:1.8.0")
                add("implementation", "androidx.compose.ui:ui")
                add("implementation", "androidx.compose.ui:ui-tooling-preview")
                add("implementation", "androidx.compose.material3:material3")
                add("testImplementation", "junit:junit:4.13.2")
                // Composants propres à `app` (barre d'onglets) : mêmes tests
                // Compose que les modules feature, mêmes versions.
                add("androidTestImplementation", "androidx.test:runner:1.6.2")
                add("androidTestImplementation", platform("androidx.compose:compose-bom:2024.09.02"))
                add("androidTestImplementation", "androidx.compose.ui:ui-test-junit4")
                add("debugImplementation", "androidx.compose.ui:ui-test-manifest")
            }

            // Bug réel trouvé en CI (checkout propre, sans cache) — reproduit
            // en local en vidant app/build/intermediates/metadata_library_dependencies_report :
            // `./gradlew build` échoue sur `:app:sdkNonMinifiedReleaseDependencyData`
            // avec "specifies file '.../dependencies.pb' which doesn't exist".
            // Incohérence interne d'AGP pour les variantes injectées par le
            // plugin androidx.baselineprofile (nonMinifiedRelease, ici, et le
            // même défaut existait pour benchmark) : la tâche qui PRODUIT ce
            // fichier (`collectXDependencies`) est elle-même désactivée par
            // AGP pour ces variantes jamais empaquetées ni publiées (`onlyIf
            // 'Task is enabled' is false`, vérifié avec --info), mais la tâche
            // avale qui en dépend ne l'est pas.
            //
            // Première tentative écartée : désactiver directement la tâche
            // `sdk*DependencyData` avale — masque le symptôme en local (le
            // fichier .pb d'une exécution antérieure traîne encore sur
            // disque) mais casse `packageBenchmark`/`packageNonMinifiedRelease`
            // sur un checkout propre (CI) : `PackageApplication.dependencyDataFile`
            // reste câblé vers un fichier qui n'existe plus jamais.
            //
            // Correctif réel : couper la fonctionnalité "SDK dependency info"
            // à la source, uniquement pour les variantes qui ne sont jamais
            // publiées (androidx.build.api.variant.ApplicationVariantBuilder.
            // dependenciesInfo, disponible dans beforeVariants — pas
            // onVariants, dont l'équivalent en lecture seule ne peut pas
            // désactiver la génération). AGP ne câble alors ni le producteur
            // ni le consommateur pour ces variantes. Seule `release` sera un
            // jour publiée : son rapport de dépendances (exigé par la Play
            // Console) reste intact.
            extensions.configure<com.android.build.api.variant.ApplicationAndroidComponentsExtension> {
                // `play` ne sert qu'à publier et à vérifier la publication : ni mesures ni profil
                // de référence, que `complete` produit (et le build complet garde sa taille).
                beforeVariants(selector().withFlavor(DISTRIBUTION to "play")) { variantBuilder ->
                    if (variantBuilder.buildType !in setOf("debug", "release")) variantBuilder.enable = false
                }
                // GitHub ne publie que `complete` : -Pinktone.completeOnly épargne le temps et le
                // disque de `play` avant une release. La CI construit les deux.
                if (rootProject.hasProperty("inktone.completeOnly")) {
                    beforeVariants(selector().withFlavor(DISTRIBUTION to "play")) { it.enable = false }
                }
                beforeVariants(selector().all()) { variantBuilder ->
                    if (variantBuilder.name != "release") {
                        variantBuilder.dependenciesInfo.includedInApk = false
                        variantBuilder.dependenciesInfo.includedInBundle = false
                    }
                }
            }
        }
    }
}

private const val DISTRIBUTION = "distribution"
