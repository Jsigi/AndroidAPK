package app.randomphotoshare;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

public final class ScheduleActivity extends Activity {
    private static final int NOTIFICATION_PERMISSION = 1;
    private static final int PHOTO_PERMISSION = 2;
    private static final long MINUTE = TimeUnit.MINUTES.toMillis(1);
    private LocalDateTime start;
    private Button dateButton;
    private Button timeButton;
    private EditText repeatMinutes;
    private EditText recipient;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        long next = PhotoReminder.nextTime(this);
        start = state != null ? LocalDateTime.parse(state.getString("start"))
                : next > System.currentTimeMillis()
                        ? LocalDateTime.ofInstant(Instant.ofEpochMilli(next), ZoneId.systemDefault())
                        : LocalDateTime.now().plusMinutes(5).truncatedTo(ChronoUnit.MINUTES);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                var safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        form.setPadding(padding, padding, padding, padding);
        scroll.addView(form, new ScrollView.LayoutParams(-1, -2));

        TextView title = addText(form, "Schedule a reminder", 28);
        title.setAccessibilityHeading(true);
        addText(form, "Tapping the notification opens Discord with a random photo attached.", 16);
        addText(form, "First reminder", 17);
        dateButton = addButton(form, "", () -> new DatePickerDialog(this, (view, year, month, day) -> {
            start = LocalDateTime.of(year, month + 1, day, start.getHour(), start.getMinute());
            updateDateTime();
        }, start.getYear(), start.getMonthValue() - 1, start.getDayOfMonth()).show());
        timeButton = addButton(form, "", () -> new TimePickerDialog(this, (view, hour, minute) -> {
            start = start.withHour(hour).withMinute(minute);
            updateDateTime();
        }, start.getHour(), start.getMinute(), DateFormat.is24HourFormat(this)).show());
        updateDateTime();

        long interval = PhotoReminder.interval(this) / MINUTE;
        repeatMinutes = addField(form, "Repeat interval in minutes", "Leave blank for one reminder",
                InputType.TYPE_CLASS_NUMBER, 6,
                state != null ? state.getString("interval") : interval == 0 ? "" : Long.toString(interval));
        recipient = addField(form, "Discord recipient reminder", "Optional name or username",
                InputType.TYPE_CLASS_TEXT, 80,
                state != null ? state.getString("recipient") : PhotoReminder.recipient(this));
        addText(form, "Choose the recipient in Discord. Android may delay notifications.", 14);

        status = addText(form, "", 15);
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        addButton(form, "Save reminder", this::save);
        if (next != 0) {
            addButton(form, "Cancel scheduled reminder", () -> {
                PhotoReminder.cancel(this);
                Toast.makeText(this, "Reminder canceled", Toast.LENGTH_SHORT).show();
                finish();
            });
        }
        form.setFocusableInTouchMode(true);
        form.requestFocus();
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("start", start.toString());
        state.putString("interval", repeatMinutes.getText().toString());
        state.putString("recipient", recipient.getText().toString());
    }

    private void updateDateTime() {
        dateButton.setText(start.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)));
        timeButton.setText(start.format(DateTimeFormatter.ofPattern(
                DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a")));
    }

    private void save() {
        long time = start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        if (time <= System.currentTimeMillis()) {
            status.setText("Choose a date and time in the future.");
            return;
        }
        String frequency = repeatMinutes.getText().toString().trim();
        int minutes = frequency.isEmpty() ? 0 : Integer.parseInt(frequency);
        if (!frequency.isEmpty() && (minutes < 1 || minutes > 525600)) {
            status.setText("Enter 1 to 525,600 minutes, or leave it blank.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION);
            return;
        }
        if (!PhotoReminder.notificationsEnabled(this)) {
            showSettings("Enable photo reminder notifications in app settings.");
            return;
        }
        if (!GalleryAccess.allowed(this)) {
            requestPermissions(GalleryAccess.permissions(), PHOTO_PERMISSION);
            return;
        }
        PhotoReminder.save(this, time, minutes * MINUTE, recipient.getText().toString().trim());
        Toast.makeText(this, "Reminder saved", Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (results.length == 0) {
            return;
        }
        if (requestCode == NOTIFICATION_PERMISSION) {
            if (results[0] == PackageManager.PERMISSION_GRANTED) {
                save();
            } else {
                showSettings("Allow notifications to get photo reminders.");
            }
        } else if (requestCode == PHOTO_PERMISSION) {
            if (GalleryAccess.allowed(this)) {
                save();
            } else {
                showSettings("Allow all photos so the reminder can pick from your gallery.");
            }
        }
    }

    private void showSettings(String message) {
        status.setText(message);
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open settings", (dialog, which) -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))
                .show();
    }

    private TextView addText(LinearLayout form, String value, int size) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        form.addView(text);
        return text;
    }

    private Button addButton(LinearLayout form, String value, Runnable action) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setOnClickListener(view -> action.run());
        form.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }

    private EditText addField(LinearLayout form, String label, String hint, int type, int max, String value) {
        EditText field = new EditText(this);
        field.setId(android.view.View.generateViewId());
        addText(form, label, 17).setLabelFor(field.getId());
        field.setSingleLine();
        field.setInputType(type);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        field.setHint(hint);
        field.setText(value);
        form.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }
}
