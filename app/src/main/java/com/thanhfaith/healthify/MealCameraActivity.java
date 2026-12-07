package com.thanhfaith.healthify;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.Bundle;
import android.util.Base64;
import android.util.Size;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.functions.FirebaseFunctionsException;

import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class MealCameraActivity extends ComponentActivity {
    static final String UID = "uid";
    static final String DAY = "day";
    static final String NAME = "name";
    static final String PORTION = "portion";
    static final String CALORIES = "calories";
    private static final int MAX_EDGE = 1024;
    private static final int MAX_IMAGE_BYTES = 1024 * 1024;
    private static final ExecutorService IMAGE_IO = Executors.newSingleThreadExecutor();

    private FirebaseAuth auth;
    private String uid;
    private CameraState state;
    private PreviewView preview;
    private ImageCapture capture;
    private ImageView photo;
    private Button action;
    private Button retake;
    private TextView status;
    private int previewStatus = R.string.camera_opening;

    private final FirebaseAuth.AuthStateListener sessionListener = auth -> {
        if (!hasSession()) {
            finish();
        }
    };

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    previewStatus = R.string.camera_permission;
                    render();
                }
            });

    public static final class CameraState extends ViewModel {
        final MutableLiveData<Integer> status = new MutableLiveData<>(0);
        Bitmap bitmap;
        boolean busy;
        boolean askedPermission;
        boolean resultConsumed;
        Estimate estimate;
    }

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        uid = getIntent().getStringExtra(UID);
        auth = AccountAuth.configuredInstance(this);
        if (!hasSession()) {
            finish();
            return;
        }
        state = new ViewModelProvider(this).get(CameraState.class);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_meal_camera);
        MainActivity.applyInsets(findViewById(R.id.screen));
        preview = findViewById(R.id.camera_preview);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        photo = findViewById(R.id.meal_photo);
        action = findViewById(R.id.camera_action);
        retake = findViewById(R.id.retake);
        status = findViewById(R.id.camera_status);

        action.setOnClickListener(view -> {
            if (state.bitmap == null) {
                takePhoto();
            } else {
                analyzePhoto();
            }
        });
        retake.setOnClickListener(view -> {
            state.bitmap = null;
            state.status.setValue(0);
        });
        findViewById(R.id.enter_manually).setOnClickListener(view -> returnToJournal(null));
        state.status.observe(this, message -> {
            if (state.estimate != null && !state.resultConsumed) {
                state.resultConsumed = true;
                returnToJournal(state.estimate);
            } else {
                render();
            }
        });
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else if (!state.askedPermission && savedState == null) {
            state.askedPermission = true;
            cameraPermission.launch(Manifest.permission.CAMERA);
        } else {
            previewStatus = R.string.camera_permission;
        }
        render();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (auth != null) {
            auth.addAuthStateListener(sessionListener);
        }
    }

    @Override
    protected void onStop() {
        if (auth != null) {
            auth.removeAuthStateListener(sessionListener);
        }
        super.onStop();
    }

    private boolean hasSession() {
        FirebaseUser user = auth == null ? null : auth.getCurrentUser();
        return uid != null && user != null && uid.equals(user.getUid());
    }

    private void startCamera() {
        var provider = ProcessCameraProvider.getInstance(this);
        provider.addListener(() -> {
            if (isDestroyed() || isFinishing() || !hasSession()) {
                return;
            }
            try {
                Preview cameraPreview = new Preview.Builder().build();
                cameraPreview.setSurfaceProvider(preview.getSurfaceProvider());
                ImageCapture imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setResolutionSelector(new ResolutionSelector.Builder()
                                .setResolutionStrategy(new ResolutionStrategy(new Size(1280, 960),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                                .build())
                        .build();
                provider.get().bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA,
                        cameraPreview, imageCapture);
                capture = imageCapture;
                previewStatus = 0;
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                previewStatus = R.string.camera_unavailable;
            } catch (Exception error) {
                previewStatus = R.string.camera_unavailable;
            }
            render();
        }, ContextCompat.getMainExecutor(this));
    }

    private void takePhoto() {
        if (capture == null || state.busy || !hasSession()) {
            return;
        }
        if (preview.getDisplay() != null) {
            capture.setTargetRotation(preview.getDisplay().getRotation());
        }
        begin(R.string.capture_pending);
        capture.takePicture(IMAGE_IO, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy image) {
                try {
                    Bitmap source = image.toBitmap();
                    float scale = Math.min(1f, (float) MAX_EDGE
                            / Math.max(source.getWidth(), source.getHeight()));
                    Matrix matrix = new Matrix();
                    matrix.postRotate(image.getImageInfo().getRotationDegrees());
                    matrix.postScale(scale, scale);
                    Bitmap normalized = Bitmap.createBitmap(source, 0, 0,
                            source.getWidth(), source.getHeight(), matrix, true);
                    runOnUiThread(() -> {
                        state.bitmap = normalized;
                        end(0);
                    });
                } catch (RuntimeException error) {
                    runOnUiThread(() -> end(R.string.capture_error));
                } finally {
                    image.close();
                }
            }

            @Override
            public void onError(@NonNull ImageCaptureException error) {
                runOnUiThread(() -> end(R.string.capture_error));
            }
        });
    }

    private void analyzePhoto() {
        if (state.busy || state.bitmap == null || !hasSession()) {
            return;
        }
        begin(R.string.analysis_pending);
        Bitmap bitmap = state.bitmap;
        IMAGE_IO.execute(() -> {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)
                    || output.size() > MAX_IMAGE_BYTES) {
                runOnUiThread(() -> end(R.string.capture_error));
                return;
            }
            String image = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
            runOnUiThread(() -> {
                if (!hasSession() || isFinishing()) {
                    end(0);
                    return;
                }
                FirebaseFunctions.getInstance().getHttpsCallable("estimateMeal")
                        .withTimeout(35, TimeUnit.SECONDS)
                        .call(Collections.singletonMap("image", image))
                        .addOnCompleteListener(task -> {
                            if (!hasSession()) {
                                end(0);
                                return;
                            }
                            if (task.isSuccessful()) {
                                handleEstimate(task.getResult().getData());
                            } else {
                                Exception cause = task.getException();
                                boolean timeout = cause instanceof FirebaseFunctionsException
                                        && ((FirebaseFunctionsException) cause).getCode()
                                        == FirebaseFunctionsException.Code.DEADLINE_EXCEEDED;
                                end(timeout ? R.string.analysis_timeout : R.string.analysis_error);
                            }
                        });
            });
        });
    }

    private void handleEstimate(Object data) {
        if (data instanceof Map<?, ?>) {
            Map<?, ?> values = (Map<?, ?>) data;
            if ("unrecognized".equals(values.get("status"))) {
                end(R.string.analysis_unrecognized);
                return;
            }
            Object name = values.get("name");
            Object portion = values.get("portion");
            Object calories = values.get("calories");
            if ("ok".equals(values.get("status")) && name instanceof String
                    && portion instanceof String && calories instanceof Number) {
                String food = ((String) name).trim();
                String serving = ((String) portion).trim();
                double kcal = ((Number) calories).doubleValue();
                if (!food.isEmpty() && food.length() <= 120 && !serving.isEmpty()
                        && serving.length() <= 120 && kcal >= 0 && kcal <= 99_999
                        && kcal == Math.rint(kcal)) {
                    state.estimate = new Estimate(food, serving, (int) kcal);
                    end(0);
                    return;
                }
            }
        }
        end(R.string.analysis_error);
    }

    private void begin(int message) {
        state.busy = true;
        state.status.setValue(message);
    }

    private void end(int message) {
        state.busy = false;
        state.status.setValue(message);
    }

    private void render() {
        boolean hasPhoto = state.bitmap != null;
        preview.setVisibility(hasPhoto ? View.INVISIBLE : View.VISIBLE);
        photo.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        photo.setImageBitmap(state.bitmap);
        action.setEnabled(!state.busy && (hasPhoto || capture != null));
        action.setText(hasPhoto ? R.string.analyze : R.string.capture);
        retake.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        retake.setEnabled(!state.busy);
        int message = state.status.getValue();
        if (message == 0) {
            message = hasPhoto ? R.string.upload_notice : previewStatus;
        }
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) {
            status.setText(message);
        }
    }

    private void returnToJournal(Estimate estimate) {
        if (hasSession()) {
            Intent result = new Intent().putExtra(UID, uid)
                    .putExtra(DAY, getIntent().getStringExtra(DAY));
            if (estimate != null) {
                result.putExtra(NAME, estimate.name).putExtra(PORTION, estimate.portion)
                        .putExtra(CALORIES, estimate.calories);
            }
            setResult(RESULT_OK, result);
        }
        finish();
    }

    private record Estimate(String name, String portion, int calories) {}
}
