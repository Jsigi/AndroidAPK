package app.randomphotoshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ThreadLocalRandom;

public class MainActivity extends Activity {
    private static final int PHOTO_PERMISSION = 1;
    private static final String DISCORD_PACKAGE = "com.discord";
    private static final int INK = 0xff181e35;
    private static final int MUTED = 0xff4d556d;
    private static final int ACCENT = 0xff3549c1;
    private static final int BACKGROUND = 0xfff5f6ff;
    private Button shareButton;
    private TextView status;
    private boolean picking;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                var safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(dp(28), dp(32), dp(28), dp(32));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        TextView title = new TextView(this);
        title.setText(getApplicationInfo().loadLabel(getPackageManager()));
        title.setTextSize(34);
        title.setTextColor(INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        content.addView(title);

        TextView description = new TextView(this);
        description.setText("Pick one photo from your phone. Choose who to send it to in Discord.");
        description.setTextSize(17);
        description.setTextColor(MUTED);
        addWithTopMargin(content, description, 12);

        shareButton = new Button(this);
        shareButton.setText("Pick & open Discord");
        shareButton.setAllCaps(false);
        shareButton.setTextSize(17);
        shareButton.setTextColor(0xffffffff);
        shareButton.setMinHeight(dp(56));
        GradientDrawable background = new GradientDrawable();
        background.setColor(ACCENT);
        background.setCornerRadius(dp(16));
        shareButton.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x40ffffff), background, null));
        shareButton.setOnClickListener(view -> requestOrPick());
        addWithTopMargin(content, shareButton, 28);

        Button schedule = new Button(this);
        schedule.setText("Schedule a reminder");
        schedule.setAllCaps(false);
        schedule.setOnClickListener(view -> startActivity(new Intent(this, ScheduleActivity.class)));
        addWithTopMargin(content, schedule, 12);

        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(MUTED);
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        addWithTopMargin(content, status, 12);
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        if ((state == null && openedFromReminder()) || (state != null && state.getBoolean("picking"))) {
            requestOrPick();
        }
    }

    protected boolean openedFromReminder() {
        return false;
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("picking", picking);
    }

    private void addWithTopMargin(LinearLayout parent, TextView child, int margin) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(margin);
        parent.addView(child, layout);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void requestOrPick() {
        if (picking) {
            return;
        }
        if (GalleryAccess.allowed(this)) {
            pickAndShare();
            return;
        }
        requestPermissions(GalleryAccess.permissions(), PHOTO_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != PHOTO_PERMISSION || results.length == 0) {
            return;
        }
        if (GalleryAccess.allowed(this)) {
            pickAndShare();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Allow all photos")
                .setMessage("To pick from your whole gallery, allow full photo access in app settings.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open settings", (dialog, which) -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))
                .show();
    }

    private void pickAndShare() {
        picking = true;
        shareButton.setEnabled(false);
        status.setText("Picking a photo…");
        new Thread(() -> {
            try {
                Photo photo = pickPhoto();
                runOnUiThread(() -> share(photo));
            } catch (RuntimeException error) {
                runOnUiThread(() -> finishPicking(GalleryAccess.allowed(this)
                        ? "Couldn’t read the gallery. Try again."
                        : "Allow full photo access and try again."));
            }
        }, "gallery-query").start();
    }

    private Photo pickPhoto() {
        Uri images = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        String[] columns = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.VOLUME_NAME,
                MediaStore.Images.Media.MIME_TYPE
        };
        try (Cursor cursor = getContentResolver().query(images, columns, null, null, null)) {
            if (cursor == null) {
                throw new IllegalStateException("Gallery query returned no cursor");
            }
            int count = cursor.getCount();
            if (count == 0) {
                return null;
            }
            if (!cursor.moveToPosition(ThreadLocalRandom.current().nextInt(count))) {
                throw new IllegalStateException("Gallery changed while choosing a photo");
            }
            Uri volume = MediaStore.Images.Media.getContentUri(cursor.getString(1));
            String type = cursor.getString(2);
            return new Photo(ContentUris.withAppendedId(volume, cursor.getLong(0)),
                    type != null && type.startsWith("image/") ? type : "image/*");
        }
    }

    private void share(Photo photo) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (photo == null) {
            finishPicking("No photos found on this phone.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_SEND)
                .setPackage(DISCORD_PACKAGE)
                .setType(photo.type())
                .putExtra(Intent.EXTRA_STREAM, photo.uri())
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(new ClipData("Photo", new String[]{photo.type()},
                new ClipData.Item(photo.uri())));
        try {
            startActivity(intent);
            finishPicking("");
        } catch (ActivityNotFoundException error) {
            finishPicking("Install or update Discord to share a photo.");
        } catch (SecurityException error) {
            finishPicking("This photo couldn’t be shared. Try again to pick another.");
        }
    }

    private void finishPicking(String message) {
        picking = false;
        shareButton.setEnabled(true);
        status.setText(message);
    }

    private record Photo(Uri uri, String type) {}
}
