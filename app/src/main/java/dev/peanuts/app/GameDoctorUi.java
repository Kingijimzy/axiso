package dev.peanuts.app;

import android.widget.TextView;

import dev.peanuts.axiso.DeviceAdvisor;
import dev.peanuts.axiso.DeviceCapability;
import dev.peanuts.axiso.EngineRouter;
import dev.peanuts.axiso.Finding;
import dev.peanuts.axiso.GameDoctor;
import dev.peanuts.axiso.SaveGuardian;
import dev.peanuts.ui.Sheet;

/**
 * The Game Doctor screen of one game (Axiso 2.0, Diagnostics): the engine route, the device advice and the newest save
 * checkpoint, one line each, read-only. It is opened from the game's Storage tab and when a start is refused.
 */
final class GameDoctorUi {
    private GameDoctorUi() {}

    /** Runs the doctor for this game as it is now (the engine route, the device, the save vault) */
    static void open(MainActivity a, Game g) {
        show(a, g, AxisoEngine.route(g, true));
    }

    /** Shows the report of one game; the route is what the engine registry answered for this start */
    static void show(MainActivity a, Game g, EngineRouter.Route route) {
        DeviceCapability cap = DeviceReader.read(a, g.titleId);
        DeviceAdvisor.Recommendation advice = DeviceAdvisor.recommend(cap);
        SaveGuardian guardian = new SaveGuardian(SaveManagerUi.vault(a));
        GameDoctor.Report report = GameDoctor.check(route, advice, null, guardian, SaveManagerUi.key(a, g));

        Sheet.Body box = new Sheet.Body(a);
        box.text(report.ok ? "No problem was found for " + g.name + "." : "Some checks need your attention before " + g.name + " can run.");
        box.note(deviceLine(cap));
        for (GameDoctor.Line l : report.lines) {
            String mark = l.severity == Finding.Severity.ERROR ? "✖  " : l.severity == Finding.Severity.WARNING ? "!  " : "•  ";
            TextView t = Ui.body(a, mark + l.text);
            if (l.severity == Finding.Severity.ERROR) t.setTextColor(Ui.col(a, R.color.pn_danger));
            else if (l.severity == Finding.Severity.WARNING) t.setTextColor(Ui.col(a, R.color.pn_accent));
            box.group(t);
        }
        box.note("This report only reads the files and the settings. It changes nothing. Recommended start: " + advice.profile.label + ".");
        new Sheet(a).setTitle("Game Doctor · " + g.name).setView(box).setPositiveButton("OK", null).show();
    }

    private static String deviceLine(DeviceCapability d) {
        String model = d.model == null || d.model.isEmpty() ? "Device not known" : d.model;
        String gpu = d.gpu == null || d.gpu.isEmpty() ? "" : " · " + d.gpu;
        String ram = d.ramMb > 0 ? " · " + d.ramGb() + " GB RAM" : "";
        return model + gpu + ram;
    }
}
