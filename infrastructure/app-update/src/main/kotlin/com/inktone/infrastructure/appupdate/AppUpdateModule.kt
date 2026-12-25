package com.inktone.infrastructure.appupdate

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.inktone.domain.service.AppUpdater
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Singleton

private const val RELEASES_URL = "https://api.github.com/repos/issa14/InkTone/releases?per_page=30"

@Module
@InstallIn(SingletonComponent::class)
object AppUpdateModule {

    @Provides
    @IntoSet
    @Singleton
    fun provideAppUpdater(@ApplicationContext context: Context): AppUpdater {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        return GitHubAppUpdater(
            installedVersion = installed.versionName.orEmpty(),
            releasesUrl = RELEASES_URL,
            client = OkHttpClient(),
            directory = File(context.cacheDir, "updates"),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            verifyApk = { apk -> isNewerPackage(context, installed, apk) },
            launchInstaller = { apk -> openInstaller(context, apk) },
        )
    }

    private fun isNewerPackage(context: Context, installed: PackageInfo, apk: File): Boolean {
        val archive = context.packageManager.getPackageArchiveInfo(apk.path, 0) ?: return false
        return archive.packageName == context.packageName &&
            PackageInfoCompat.getLongVersionCode(archive) > PackageInfoCompat.getLongVersionCode(installed)
    }

    /** Si l'app n'a pas encore le droit d'installer, l'installateur le demande lui-même. */
    private fun openInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.appupdate", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }
}
