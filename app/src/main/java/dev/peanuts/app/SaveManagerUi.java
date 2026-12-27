package dev.peanuts.app;

import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import dev.peanuts.axiso.PortProbe;
import dev.peanuts.axiso.SaveGuardian;
import dev.peanuts.ui.Sheet;

/**
 * Save Manager: Save Guardian checkpoints of the picked user's save folder (Axiso 2.0, Save Guardian). One checkpoint is a
 * copy of the save folder with a SHA-256 manifest, kept in the app's own vault (save-guardian/&lt;key&gt;/). A restore
 * checks the checkpoint first, keeps the current save as a "before-restore" checkpoint, then makes the save folder match
 * the checkpoint. SaveStore's own backups (Back up saves / Restore saves) stay as they are: this adds a second, checked
 * copy in app storage, made when the player asks or when a checkpoint is restored.
 */
final class SaveManagerUi {
    private SaveManagerUi() {}

    /** The checkpoint vault under the app's storage */
    static File vault(Context c) { return new File(AppStorage.root(c), "save-guardian"); }

    /** The vault key of the picked user's save of one game */
    static String key(Context c, Game g) { return Folders.saveId(g) + "-" + UserSaves.uid(c, g); }

    static void open(MainActivity a, Game g) {
        if (!SaveUi.ready(a, g, "open save checkpoints")) return;
        File save = UserSaves.save(a, g);
        if (save == null) { a.error("This game has no save folder yet: start it once, then make a checkpoint."); return; }
        SaveGuardian sg = new SaveGuardian(vault(a));
        String key = key(a, g);
        List<File> list;
        try { list = sg.list(key); } catch (RuntimeException e) { list = new ArrayList<>(); }
        String[] labels = new String[list.size() + 1];
        labels[0] = "Create a checkpoint now";
        for (int i = 0; i < list.size(); i++) {
            File f = list.get(i);
            labels[i + 1] = f.getName() + "\n" + SaveStore.size(PortProbe.bytesUnder(f)) + " · tap to check and restore";
        }
        final List<File> checks = list;
        new Sheet(a).setTitle("Save checkpoints · " + UserSaves.saveOf(a, g, "save"))
                .setItems(labels, (d, w) -> {
                    if (w == 0) create(a, g, sg, key, save);
                    else pick(a, g, sg, key, save, checks.get(w - 1));
                })
                .setNeutralButton("Prune old", (d, w) -> prune(a, g, sg, key))
                .setNegativeButton("Close", null).show();
    }

    private static void create(MainActivity a, Game g, SaveGuardian sg, String key, File save) {
        AlertDialog wait = new Sheet(a).setMessage("Saving a checkpoint of " + UserSaves.saveOf(a, g, "save") + "…").setCancelable(false).show();
        new Thread(() -> {
            File made = null;
            boolean good = false;
            String err = null;
            try {
                made = sg.checkpoint(key, save, "manual");
                good = sg.verify(made);
            } catch (IOException | RuntimeException e) {
                err = msg(e);
            }
            final File fm = made;
            final boolean fg = good;
            final String fe = err;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                if (fe != null) {
                    Ui.explain(a, "No checkpoint made", "The save could not be copied. It was only read, never changed.", fe + "\nSave: " + save)
                            .setPositiveButton("OK", null).show();
                } else if (!fg) {
                    Ui.explain(a, "Checkpoint not kept", "The copy did not check out, so it will not be listed or restored. The save was not changed.", fm == null ? "" : fm.getPath())
                            .setPositiveButton("OK", null).show();
                } else {
                    Ui.explain(a, "Checkpoint made", "The copy was checked file by file. Restore it from the list when you need it.", fm.getPath())
                            .setPositiveButton("OK", null).show();
                }
            });
        }, "axiso-save-checkpoint").start();
    }

    private static void pick(MainActivity a, Game g, SaveGuardian sg, String key, File save, File check) {
        Ui.confirmDanger(a, "Restore save from this checkpoint?",
                UserSaves.yours(a, g) + " is replaced with the checkpoint " + check.getName() + ". The current save is kept first as a \"before-restore\" checkpoint. "
                        + "A damaged checkpoint is refused before anything in the save folder is changed.\n\nSave: " + save,
                "Restore", () -> {
                    if (!SaveUi.ready(a, g, "restore")) return;
                    AlertDialog wait = new Sheet(a).setMessage("Restoring " + UserSaves.saveOf(a, g, "save") + "…").setCancelable(false).show();
                    new Thread(() -> {
                        File before = null;
                        String err = null;
                        try {
                            before = sg.restore(key, check, save);
                        } catch (IOException | RuntimeException e) {
                            err = msg(e);
                        }
                        final File fb = before;
                        final String fe = err;
                        a.runOnUiThread(() -> {
                            wait.dismiss();
                            if (a.isFinishing()) return;
                            UserSaves.changed(a, g);
                            if (fe != null) {
                                Ui.explain(a, "Not restored", "The save was not changed. A damaged checkpoint is refused before anything is touched.", fe + "\nSave: " + save)
                                        .setPositiveButton("OK", null).show();
                            } else {
                                Ui.explain(a, "Save restored", "The save folder matches the checkpoint again.", (fb != null ? "The old save is kept at: " + fb.getPath() : "The save folder was empty before."))
                                        .setPositiveButton("OK", null).show();
                            }
                        });
                    }, "axiso-save-restore").start();
                });
    }

    private static void prune(MainActivity a, Game g, SaveGuardian sg, String key) {
        AlertDialog wait = new Sheet(a).setMessage("Removing old checkpoints…").setCancelable(false).show();
        new Thread(() -> {
            int n = 0;
            String err = null;
            try {
                n = sg.prune(key, 3);
            } catch (RuntimeException e) {
                err = msg(e);
            }
            final int fn = n;
            final String fe = err;
            a.runOnUiThread(() -> {
                wait.dismiss();
                if (a.isFinishing()) return;
                String text = fe != null ? "Old checkpoints could not be removed: " + fe
                        : fn == 0 ? "Nothing was removed. The newest 3 checkpoints are kept." : "Removed " + fn + " old checkpoint" + (fn == 1 ? "" : "s") + ". The newest 3 are kept.";
                dev.peanuts.ui.Toasts.makeText(a, text, Toast.LENGTH_LONG).show();
            });
        }, "axiso-save-prune").start();
    }

    static String msg(Throwable e) { return e.getMessage() != null ? e.getMessage() : e.toString(); }
}
