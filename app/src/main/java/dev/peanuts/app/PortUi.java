package dev.peanuts.app;

import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.peanuts.axiso.Finding;
import dev.peanuts.axiso.GameIdentity;
import dev.peanuts.axiso.LibraryIdentities;
import dev.peanuts.axiso.PortDoctor;
import dev.peanuts.axiso.PortFacts;
import dev.peanuts.axiso.PortInstaller;
import dev.peanuts.axiso.PortProbe;
import dev.peanuts.axiso.PortRegistry;
import dev.peanuts.axiso.PortWorkshop;
import dev.peanuts.ui.Sheet;

/**
 * Android port importer and Port Doctor screen (Axiso 2.0, Android port importer). The player picks the port's own base
 * APK, then (when it has them) its split APKs and its OBB file. The picked documents are copied into app cache, read with
 * PackageManager (PortReader), copied into the managed folder ports/&lt;package&gt;/ by PortInstaller and checked by
 * PortDoctor; the findings are the Port Doctor screen. A port is started through its own launcher screen once Android
 * has it installed; the managed APKs can be handed to Android's installer here. The player's picked files are only read.
 * Port Workshop (Axiso 2.0): a backup package of a managed port is made into a zip and shared, and a backup package from
 * another phone is checked against its recipe before it replaces the managed copy (PortWorkshop).
 */
final class PortUi {
    static final int PICK_BASE = 43, PICK_SPLITS = 44, PICK_OBB = 45, PICK_ZIP = 46;
    private static final String INSTALL_ACTION = ".AXISO_PORT_INSTALL";

    private static File base, tempRoot;
    private static final List<File> splits = new ArrayList<>();
    private static final List<File> obbs = new ArrayList<>();
    private static PortProbe.Info info;
    private static boolean receiverOn;
    private static MainActivity front;

    private PortUi() {}

    /** Settings › Help › Android ports: the imported ports, or the start of an import */
    static void manage(MainActivity a) {
        front = a;
        List<PortRegistry.Entry> list;
        try {
            list = PortRegistry.load(AppStorage.root(a));
        } catch (IOException e) {
            a.error("The port list cannot be read: " + e.getMessage());
            return;
        }
        String[] labels = new String[list.size() + 2];
        for (int i = 0; i < list.size(); i++) {
            PortRegistry.Entry e = list.get(i);
            labels[i] = e.packageName + (e.versionName.isEmpty() ? "" : " " + e.versionName) + " · " + (e.ok ? "checks passed" : "needs fixes");
        }
        labels[list.size()] = "Import a port…";
        labels[list.size() + 1] = "Restore a backup package…";
        final List<PortRegistry.Entry> entries = list;
        new Sheet(a).setTitle("Android ports")
                .setItems(labels, (d, w) -> {
                    if (w == entries.size()) importPick(a);
                    else if (w == entries.size() + 1) workshopPick(a);
                    else detail(a, entries.get(w).packageName);
                })
                .setNegativeButton("Close", null).show();
    }

    /** Starts an import: explain, then pick the base APK */
    static void importPick(MainActivity a) {
        front = a;
        Ui.explain(a, "Import an Android port",
                        "Pick the port's base APK file. If the port has split APKs or an OBB data file, you can add them next. "
                                + "Axiso copies your files into its own folder and checks them; your picked files are only read.",
                        "Use only port files that you made or may use. This build has no phone test of a port start yet, so the importer stays marked as not built in the engine list.")
                .setPositiveButton("Pick base APK", (d, w) -> {
                    reset();
                    tempRoot = new File(a.getCacheDir(), "axiso-port-import-" + System.nanoTime());
                    pick(a, PICK_BASE, false, "Pick the port's base APK");
                })
                .setNegativeButton("Cancel", null).show();
    }

    private static void reset() {
        base = null;
        info = null;
        splits.clear();
        obbs.clear();
    }

    private static void pick(MainActivity a, int request, boolean multi, String toast) {
        dev.peanuts.ui.Toasts.makeText(a, toast, Toast.LENGTH_LONG).show();
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (multi) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        a.startActivityForResult(i, request);
    }

    /** MainActivity.onActivityResult: the picked base APK, split APKs, OBB files or a backup package */
    static boolean documentResult(MainActivity a, int request, Intent data) {
        if (request == PICK_ZIP) {
            if (data == null || data.getData() == null) return true;
            try {
                File f = withExt(copy(a, data.getData(), "backup.zip"), ".zip");
                workshopRestore(a, f);
            } catch (IOException | RuntimeException e) {
                a.error("Could not read the picked file: " + msg(e));
            }
            return true;
        }
        if (request != PICK_BASE && request != PICK_SPLITS && request != PICK_OBB) return false;
        front = a;
        if (tempRoot == null) tempRoot = new File(a.getCacheDir(), "axiso-port-import-" + System.nanoTime());
        try {
            if (request == PICK_BASE) {
                Uri u = data.getData();
                if (u == null) return true;
                File f = withExt(copy(a, u, "base.apk"), ".apk");
                if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
                    a.error("That file is not an APK. Pick the port's base APK file.");
                    return true;
                }
                base = f;
                splits.clear();
                obbs.clear();
                info = PortReader.archiveInfo(a, f);
                if (!PortProbe.validPackage(info.packageName)) {
                    a.error(f.getName() + " is not an Android app package: no package name was found. Pick the port's base APK file.");
                    base = null;
                    info = null;
                    return true;
                }
            } else if (info == null || base == null) {
                a.error("Pick the port's base APK first.");
                return true;
            } else {
                List<Uri> uris = uris(data);
                for (Uri u : uris) {
                    if (request == PICK_SPLITS) {
                        File f = withExt(copy(a, u, "split.apk"), ".apk");
                        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
                        PortProbe.Info si = PortReader.archiveInfo(a, f);
                        if (!si.packageName.isEmpty() && !si.packageName.equals(info.packageName)) continue;   // not this port
                        splits.add(f);
                    } else {
                        File f = withExt(copy(a, u, "data.obb"), ".obb");
                        if (f.getName().toLowerCase(Locale.ROOT).endsWith(".obb")) obbs.add(f);
                    }
                }
            }
            showChooser(a);
        } catch (IOException | RuntimeException e) {
            a.error("Could not read the picked file: " + msg(e));
        }
        return true;
    }

    private static List<Uri> uris(Intent data) {
        List<Uri> out = new ArrayList<>();
        ClipData cd = data.getClipData();
        if (cd != null) {
            for (int i = 0; i < cd.getItemCount(); i++) {
                Uri u = cd.getItemAt(i).getUri();
                if (u != null) out.add(u);
            }
        }
        if (out.isEmpty() && data.getData() != null) out.add(data.getData());
        return out;
    }

    /** Copies the picked document into the import cache folder under its own safe name; the picked file is only read */
    private static File copy(MainActivity a, Uri u, String fallback) throws IOException {
        String name = fallback;
        try (Cursor cur = a.getContentResolver().query(u, new String[] {DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                String safe = CopyPlan.safeName(cur.getString(0));
                if (safe != null) name = safe;
            }
        } catch (RuntimeException e) { /* the fallback name is used */ }
        if (tempRoot == null) tempRoot = new File(a.getCacheDir(), "axiso-port-import-" + System.nanoTime());
        if (!tempRoot.isDirectory() && !tempRoot.mkdirs()) throw new IOException("cannot make " + tempRoot);
        File out = new File(tempRoot, name);
        for (int n = 2; out.exists(); n++) out = new File(tempRoot, n + "-" + name);
        try (InputStream in = a.getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(out)) {
            if (in == null) throw new IOException("cannot open the picked file");
            byte[] b = new byte[1 << 16];
            int k;
            while ((k = in.read(b)) > 0) o.write(b, 0, k);
        }
        return out;
    }

    private static File withExt(File f, String ext) {
        if (f.getName().toLowerCase(Locale.ROOT).endsWith(ext)) return f;
        File n = new File(f.getParentFile(), f.getName() + ext);
        return f.renameTo(n) ? n : f;
    }

    /** The import sheet: what is picked, and the buttons to add splits, add OBB files or import */
    private static void showChooser(MainActivity a) {
        if (info == null || base == null) return;
        StringBuilder m = new StringBuilder();
        m.append("Port: ").append(info.packageName).append(info.versionName.isEmpty() ? "" : " " + info.versionName).append("\n");
        m.append("Base APK: ").append(base.getName()).append(" (").append(SaveStore.size(base.length())).append(")\n");
        m.append("Split APKs: ").append(splits.isEmpty() ? "none" : names(splits)).append("\n");
        m.append("OBB files: ").append(obbs.isEmpty() ? "none picked" : names(obbs));
        Sheet.Body box = new Sheet.Body(a);
        box.text(m.toString());
        AlertDialog[] dlg = new AlertDialog[1];
        box.group(Ui.button(a, "Add split APKs…", Ui.Kind.SOFT, v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            pick(a, PICK_SPLITS, true, "Pick the split APKs of " + info.packageName + " (all at once)");
        }));
        box.group(Ui.button(a, "Add OBB file…", Ui.Kind.SOFT, v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            pick(a, PICK_OBB, true, "Pick the OBB data file of " + info.packageName);
        }));
        box.group(Ui.button(a, "Import and check", Ui.Kind.PRIMARY, v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            importNow(a);
        }));
        box.group(Ui.button(a, "Cancel", Ui.Kind.QUIET, v -> {
            if (dlg[0] != null) dlg[0].dismiss();
            reset();
        }));
        box.note("Your picked files are only read. The import copies them into the app's own ports folder and checks them.");
        dlg[0] = new Sheet(a).setTitle("Import " + info.packageName).setView(box).show();
    }

    /** Copies the picked files into the managed folder, then diagnoses the copy and shows Port Doctor */
    private static void importNow(MainActivity a) {
        if (base == null || info == null) return;
        final File fBase = base;
        final List<File> fSplits = new ArrayList<>(splits);
        final List<File> fObbs = new ArrayList<>(obbs);
        final PortProbe.Info fInfo = info;
        final File fTemp = tempRoot;
        final File root = AppStorage.root(a);
        final int freeMb = freeMb(a);
        AlertDialog wait = new Sheet(a).setMessage("Copying and checking " + fInfo.packageName + "…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            List<Finding> found = null;
            PortFacts facts = null;
            try {
                File obbSrc;
                if (!fObbs.isEmpty()) {
                    obbSrc = new File(fTemp, "obb");
                    if (!obbSrc.isDirectory() && !obbSrc.mkdirs()) throw new IOException("cannot make " + obbSrc);
                    for (File o : fObbs) {
                        File to = new File(obbSrc, o.getName());
                        if (!to.exists()) Files.copy(o.toPath(), to.toPath());
                    }
                } else {
                    obbSrc = PortReader.obbFolder(fInfo.packageName);
                }
                facts = PortInstaller.install(root, fBase, fSplits, obbSrc, fInfo, Build.VERSION.SDK_INT, freeMb);
                found = PortDoctor.diagnose(facts);
                PortRegistry.add(root, new PortRegistry.Entry(fInfo.packageName, fInfo.packageName, facts.versionName, facts.versionCode,
                        System.currentTimeMillis(), PortDoctor.ok(found), facts.apkBytes, facts.obbBytes));
            } catch (IOException | RuntimeException e) {
                err = msg(e);
            }
            if (err == null) {
                try {   // the library's identity row; a failure here never undoes the import
                    LibraryIdentities.put(root, GameIdentity.androidPort(fInfo.packageName, fInfo.packageName, facts == null ? "" : facts.versionName), System.currentTimeMillis());
                } catch (IOException | RuntimeException ignored) { /* filled in again on the next Home resume */ }
            }
            final String fe = err;
            final PortFacts ff = facts;
            final List<Finding> fl = found;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                if (fe != null) {
                    Ui.explain(a, "Port not imported", "The files were not copied into the app. Any earlier copy of this port stays as it was.",
                            fe + "\nPicked base: " + fBase).setPositiveButton("OK", null).show();
                } else {
                    reset();
                    report(a, fInfo.packageName, ff, fl);
                }
            });
        }, "axiso-port-import").start();
    }

    /** The Port Doctor screen: every finding with its safe next step, then start or install the managed copy */
    private static void report(MainActivity a, String pkg, PortFacts f, List<Finding> findings) {
        StringBuilder b = new StringBuilder();
        if (f != null) {
            b.append(pkg).append(f.versionName == null || f.versionName.isEmpty() ? "" : " " + f.versionName).append("\n");
            b.append("Files: APKs ").append(SaveStore.size(f.apkBytes)).append(", OBB ").append(SaveStore.size(f.obbBytes))
                    .append(f.dataFolderPresent ? ", game data found" : ", no game-data folder yet").append("\n");
            b.append("Storage needed: about ").append(f.neededMb()).append(" MB; free now: ").append(f.freeStorageMb >= 0 ? f.freeStorageMb + " MB" : "not read").append("\n");
        }
        if (findings != null) {
            for (Finding x : findings) {
                String mark = x.severity == Finding.Severity.ERROR ? "✖  " : x.severity == Finding.Severity.WARNING ? "!  " : "•  ";
                b.append("\n").append(mark).append(x.message);
                if (x.fix != null && !x.fix.isEmpty()) b.append(" ").append(x.fix);
            }
        }
        boolean ok = findings != null && PortDoctor.ok(findings);
        String head = ok ? "The checks passed. The copy is in the app's ports folder." : "Some checks found a problem. Fix it, then check again.";
        Ui.explain(a, "Port Doctor · " + pkg, head + "\n\n" + b, "Managed copy: " + PortInstaller.portDir(AppStorage.root(a), pkg))
                .setPositiveButton("Start port", (d, w) -> launch(a, pkg))
                .setNeutralButton("Install port APK", (d, w) -> installApk(a, pkg))
                .setNegativeButton("Close", null).show();
    }

    private static void detail(MainActivity a, String pkg) {
        String[] actions = {"Start port", "Install port APK", "Check again (Port Doctor)", "Make a backup package…", "Forget from list (files stay)"};
        new Sheet(a).setTitle(pkg).setItems(actions, (d, w) -> {
            if (w == 0) launch(a, pkg);
            else if (w == 1) installApk(a, pkg);
            else if (w == 2) recheck(a, pkg);
            else if (w == 3) backup(a, pkg);
            else forget(a, pkg);
        }).setNegativeButton("Close", null).show();
    }

    /** Port Workshop: pick a backup package to check and restore into the app's ports folder */
    private static void workshopPick(MainActivity a) {
        front = a;
        Ui.explain(a, "Restore a backup package",
                        "Pick a backup package (.zip) that Axiso made for a port. Axiso checks every file against the package's recipe "
                                + "(size and SHA-256) before it replaces the app's copy of that port.",
                        "A backup package holds the port's APK and OBB files. Use only packages you made or may use.")
                .setPositiveButton("Pick backup package", (d, w) -> {
                    tempRoot = new File(a.getCacheDir(), "axiso-port-import-" + System.nanoTime());
                    pick(a, PICK_ZIP, false, "Pick the port's backup package");
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Port Workshop: writes a backup package of the managed copy into the share folder and opens the share sheet */
    private static void backup(MainActivity a, final String pkg) {
        final File root = AppStorage.root(a);
        final File dir = PortInstaller.portDir(root, pkg);
        final PortRegistry.Entry e;
        try {
            e = PortRegistry.get(root, pkg);
        } catch (IOException ex) {
            a.error("The port list cannot be read: " + msg(ex));
            return;
        }
        if (dir == null || !dir.isDirectory()) { a.error("The app has no copy of " + pkg + ". Import the port again."); return; }
        final String label = e != null && !e.label.isEmpty() ? e.label : pkg;
        final String version = e != null ? e.versionName : "";
        final int code = e != null ? e.versionCode : 0;
        final AlertDialog wait = new Sheet(a).setMessage("Making the backup package of " + pkg + "…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            File zip = null;
            PortWorkshop.Recipe recipe = null;
            try {
                recipe = PortWorkshop.scan(dir, pkg, label, version, code, System.currentTimeMillis());
                File share = AxisoShare.dir(a);
                if (!share.isDirectory() && !share.mkdirs()) throw new IOException("cannot make " + share);
                zip = new File(share, AxisoShare.name("axiso-port-", pkg, ".zip"));
                PortWorkshop.pack(dir, recipe, zip);
            } catch (IOException | RuntimeException ex) {
                err = msg(ex);
            }
            final String fe = err;
            final File fz = zip;
            final PortWorkshop.Recipe fr = recipe;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                if (fe != null) {
                    Ui.explain(a, "Backup package not made", "No backup package was written. The app's copy of the port is unchanged.",
                            fe + "\nManaged copy: " + dir).setPositiveButton("OK", null).show();
                } else {
                    dev.peanuts.ui.Toasts.makeText(a, "Backup package made: " + PortWorkshop.describe(fr), Toast.LENGTH_LONG).show();
                    AxisoShare.send(a, fz, "application/zip", "Axiso port backup: " + pkg, "Share the backup package");
                }
            });
        }, "axiso-port-backup").start();
    }

    /** Port Workshop: checks a backup package and makes it the managed copy, then runs Port Doctor on it */
    private static void workshopRestore(MainActivity a, final File zip) {
        final File root = AppStorage.root(a);
        final int freeMb = freeMb(a);
        final AlertDialog wait = new Sheet(a).setMessage("Checking the backup package…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            PortFacts facts = null;
            List<Finding> found = null;
            String pkg = null;
            String label = "";
            try {
                PortWorkshop.Recipe r = PortWorkshop.restore(root, zip);
                pkg = r.packageName;
                label = r.label;
                PortProbe.Info ri = new PortProbe.Info();
                ri.packageName = r.packageName;
                ri.versionName = r.versionName;
                ri.versionCode = r.versionCode;
                facts = PortInstaller.scan(root, pkg, ri, Build.VERSION.SDK_INT, freeMb);
                found = PortDoctor.diagnose(facts);
                PortRegistry.add(root, new PortRegistry.Entry(pkg, label.isEmpty() ? pkg : label, r.versionName, r.versionCode,
                        System.currentTimeMillis(), PortDoctor.ok(found), facts.apkBytes, facts.obbBytes));
            } catch (IOException | RuntimeException e) {
                err = msg(e);
            }
            final String fe = err;
            final String fp = pkg;
            if (fe == null && fp != null) {
                try {
                    LibraryIdentities.put(root, GameIdentity.androidPort(fp, label.isEmpty() ? fp : label, facts == null ? "" : facts.versionName), System.currentTimeMillis());
                } catch (IOException | RuntimeException ignored) { /* filled in again on the next Home resume */ }
            }
            final PortFacts ff = facts;
            final List<Finding> fl = found;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                if (fe != null) {
                    Ui.explain(a, "Backup package not restored",
                            "Every file is checked against the package's recipe before it is used, so nothing was changed. An earlier copy of the port stays as it was.",
                            fe).setPositiveButton("OK", null).show();
                } else {
                    report(a, fp, ff, fl);
                }
            });
        }, "axiso-port-restore").start();
    }

    /** Starts the port through its own launcher screen; Android needs the port package installed for that */
    private static void launch(MainActivity a, String pkg) {
        PortRegistry.Entry e;
        try {
            e = PortRegistry.get(AppStorage.root(a), pkg);
        } catch (IOException ex) {
            a.error("The port list cannot be read: " + msg(ex));
            return;
        }
        if (e == null) { a.error("This port is not imported."); return; }
        if (!e.ok) { a.error("Port Doctor found a problem with this port. Fix it, then check again before starting."); return; }
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
        try {
            a.startActivity(i);
        } catch (ActivityNotFoundException ex) {
            Ui.explain(a, "The port does not start yet",
                            "Android has not installed " + pkg + " on this phone, or it has no launcher screen. Install the port's APK files from the app's copy, then start it.",
                            "Managed copy: " + PortInstaller.portDir(AppStorage.root(a), pkg))
                    .setPositiveButton("Install port APK", (d, w) -> installApk(a, pkg))
                    .setNegativeButton("Close", null).show();
        }
    }

    /** Re-runs Port Doctor on the managed copy, without a new import */
    private static void recheck(MainActivity a, String pkg) {
        final File root = AppStorage.root(a);
        final int freeMb = freeMb(a);
        final PortRegistry.Entry old;
        try {
            old = PortRegistry.get(root, pkg);
        } catch (IOException e) {
            a.error("The port list cannot be read: " + msg(e));
            return;
        }
        AlertDialog wait = new Sheet(a).setMessage("Checking " + pkg + "…").setCancelable(false).show();
        new Thread(() -> {
            String err = null;
            PortFacts facts = null;
            List<Finding> found = null;
            try {
                PortProbe.Info ri = new PortProbe.Info();
                ri.packageName = pkg;
                if (old != null) {
                    ri.versionName = old.versionName;
                    ri.versionCode = old.versionCode;
                }
                facts = PortInstaller.scan(root, pkg, ri, Build.VERSION.SDK_INT, freeMb);
                found = PortDoctor.diagnose(facts);
                PortRegistry.add(root, new PortRegistry.Entry(pkg, old != null ? old.label : pkg, facts.versionName, facts.versionCode,
                        old != null ? old.importedAt : System.currentTimeMillis(), PortDoctor.ok(found), facts.apkBytes, facts.obbBytes));
            } catch (IOException | RuntimeException e) {
                err = msg(e);
            }
            final String fe = err;
            final PortFacts ff = facts;
            final List<Finding> fl = found;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                if (fe != null) a.error("Port Doctor could not check " + pkg + ": " + fe);
                else report(a, pkg, ff, fl);
            });
        }, "axiso-port-check").start();
    }

    private static void forget(MainActivity a, String pkg) {
        final File dir = PortInstaller.portDir(AppStorage.root(a), pkg);
        Ui.confirmDanger(a, "Forget " + pkg + "?",
                "The entry goes from the Android ports list. The app's managed copy stays at " + dir + "; nothing is deleted.",
                "Forget", () -> {
                    try {
                        PortRegistry.remove(AppStorage.root(a), pkg);
                        LibraryIdentities.remove(AppStorage.root(a), GameIdentity.androidPort(pkg, "", "").key());
                        dev.peanuts.ui.Toasts.makeText(a, pkg + " removed from the list. Its files stay.", Toast.LENGTH_LONG).show();
                    } catch (IOException e) {
                        a.error("The port list cannot be written: " + msg(e));
                    }
                });
    }

    /** Hands the managed APKs (base and splits) to Android's installer; Android asks the player to confirm */
    private static void installApk(MainActivity a, String pkg) {
        front = a;
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            new Sheet(a).setTitle("Allow installs")
                    .setMessage("To install the port, allow Axiso to install apps (\"Install unknown apps\"), then come back and tap Install port APK again.")
                    .setPositiveButton("Open settings", (d, w) -> a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        File dir = PortInstaller.portDir(AppStorage.root(a), pkg);
        File[] files = dir == null ? null : new File(dir, PortInstaller.APK_DIR).listFiles();
        final List<File> apks = new ArrayList<>();
        if (files != null) {
            for (File f : files) if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) apks.add(f);
        }
        if (apks.isEmpty()) { a.error("No port APK is in the app's copy of " + pkg + ". Import the port again."); return; }
        try {
            commit(a.getApplicationContext(), apks);
        } catch (IOException | RuntimeException e) {
            a.error("The port was not installed: " + msg(e));
        }
    }

    private static void commit(Context app, List<File> apks) throws IOException {
        receiver(app);
        PackageInstaller pi = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        long total = 0;
        for (File f : apks) total += f.length();
        sp.setSize(total);
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            for (File f : apks) {
                try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite(f.getName(), 0, f.length())) {
                    byte[] b = new byte[1 << 16];
                    int k;
                    while ((k = in.read(b)) > 0) out.write(b, 0, k);
                    s.fsync(out);
                }
            }
            Intent i = new Intent(app.getPackageName() + INSTALL_ACTION).setPackage(app.getPackageName());
            PendingIntent sender = PendingIntent.getBroadcast(app, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            s.commit(sender.getIntentSender());
        } catch (IOException | RuntimeException e) {
            pi.abandonSession(id);
            throw e;
        }
    }

    /** The installer's answers for the port install: its confirmation screen, success, or why it failed */
    private static synchronized void receiver(Context app) {
        if (receiverOn) return;
        receiverOn = true;
        BroadcastReceiver rx = new BroadcastReceiver() {
            @Override @SuppressWarnings("deprecation")
            public void onReceive(Context c, Intent i) {
                int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                MainActivity a = front;
                if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = Build.VERSION.SDK_INT >= 33 ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class) : (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm == null) return;
                    if (Build.VERSION.SDK_INT < 33 && !Updater.confirmIntent(c, confirm)) return;
                    if (a != null && !a.isFinishing() && !a.isDestroyed()) a.startActivity(confirm);
                } else if (st == PackageInstaller.STATUS_SUCCESS) {
                    dev.peanuts.ui.Toasts.makeText(c, "Port installed. Tap Start port.", Toast.LENGTH_LONG).show();
                } else if (st != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    if (a != null && !a.isFinishing()) a.error("Port not installed: " + (m != null ? m : "the installer answered status " + st + "."));
                }
            }
        };
        dev.peanuts.InternalBroadcast.register(app, rx, new IntentFilter(app.getPackageName() + INSTALL_ACTION));
    }

    private static int freeMb(MainActivity a) {
        try {
            return (int) (new StatFs(a.getFilesDir().getPath()).getAvailableBytes() / (1024L * 1024L));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static String names(List<File> files) {
        StringBuilder b = new StringBuilder();
        for (File f : files) {
            if (b.length() > 0) b.append(", ");
            b.append(f.getName());
        }
        return b.toString();
    }

    private static String msg(Throwable e) { return e.getMessage() != null ? e.getMessage() : e.toString(); }
}
