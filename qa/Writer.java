package qa.tiho;

import android.app.Activity;
import android.health.connect.*;
import android.health.connect.datatypes.*;
import android.os.*;
import android.widget.TextView;
import java.time.*;
import java.util.ArrayList;

/** Disposable API 36+ emulator only. Never linked to the product. */
public class Writer extends Activity {
    private Metadata metadata(String id) {
        return new Metadata.Builder().setClientRecordId(id)
            .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED).build();
    }
    public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView label = new TextView(this);
        setContentView(label);
        if (!intentIsTest()) { label.setText("Synthetic data writer for disposable emulators"); return; }
        ArrayList<android.health.connect.datatypes.Record> rows = new ArrayList<>();
        if (getIntent().getBooleanExtra("later", false)) {
            Instant end = Instant.now().minusSeconds(7200);
            rows.add(new SleepSessionRecord.Builder(metadata("later"), end.minusSeconds(27000),end)
                .setTitle("Demo nap").build());
        } else for (int d = 7; d > 0; --d) {
            Instant start = LocalDate.now().minusDays(d).atStartOfDay(ZoneId.systemDefault()).toInstant();
            Instant noon = start.plusSeconds(43200);
            rows.add(new StepsRecord.Builder(metadata("steps"+d), noon, noon.plusSeconds(3600), 4000+d*100).build());
            if (getPackageName().endsWith("alpha")) {
                rows.add(new SleepSessionRecord.Builder(metadata("sleep"+d), start, start.plusSeconds(23400+d*600)).build());
                if (d % 2 == 1) rows.add(new ExerciseSessionRecord.Builder(metadata("walk"+d),
                    noon, noon.plusSeconds(1200), ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING).setTitle("Парк").build());
            }
        }
        getSystemService(HealthConnectManager.class).insertRecords(rows, getMainExecutor(),
            new OutcomeReceiver<InsertRecordsResponse,HealthConnectException>() {
                public void onResult(InsertRecordsResponse result) { label.setText("Inserted "+result.getRecords().size()); }
                public void onError(HealthConnectException e) { label.setText("Error "+e.getErrorCode()+" "+e.getMessage()); }
            });
    }
    private boolean intentIsTest() {
        return Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone");
    }
}
