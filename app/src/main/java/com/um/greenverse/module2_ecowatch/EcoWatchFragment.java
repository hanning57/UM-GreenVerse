package com.um.greenverse.module2_ecowatch;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.um.greenverse.R;
import com.um.greenverse.core.EcoPointManager;
import com.um.greenverse.core.SessionManager;

import java.text.DateFormat;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Module 2: EcoWatch environmental reporting and peer resolution. */
public class EcoWatchFragment extends Fragment {

    private static final String COLLECTION_REPORTS = "hazardReports";
    private static final int REPORT_POINTS_REWARD = 10;
    private static final int RESOLUTION_POINTS_REWARD = 20;

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private LinearLayout reportsLayout;
    private ProgressBar progressBar;
    private TextView emptyText;
    private boolean showingMyReports = false;
    private FusedLocationProviderClient locationClient;
    private Location lastLocation;

    private Uri selectedBeforePhoto;
    private Uri selectedAfterPhoto;
    private String lastAiSuggestion = "";
    private ImageView activeBeforePreview;
    private ImageView activeAfterPreview;
    private Spinner activeCategorySpinner;
    private AlertDialog createDialog;
    private AlertDialog resolveDialog;
    private Uri pendingBeforeCameraUri;
    private Uri pendingAfterCameraUri;
    private Boolean pendingCameraBefore;

    private final ActivityResultLauncher<String> locationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (Boolean.TRUE.equals(granted)) {
                    fetchLastLocation();
                } else {
                    showToast("Location permission denied. You can enter the place manually.");
                }
            });

    private final ActivityResultLauncher<String> beforePhotoPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedBeforePhoto = uri;
                    lastAiSuggestion = "";
                    if (activeBeforePreview != null) activeBeforePreview.setImageURI(uri);
                    suggestHazardCategory(uri);
                }
            });

    private final ActivityResultLauncher<String> afterPhotoPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedAfterPhoto = uri;
                    if (activeAfterPreview != null) activeAfterPreview.setImageURI(uri);
                }
            });

    private final ActivityResultLauncher<Uri> beforeCameraCapture =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (Boolean.TRUE.equals(success) && pendingBeforeCameraUri != null) {
                    selectedBeforePhoto = pendingBeforeCameraUri;
                    lastAiSuggestion = "";
                    if (activeBeforePreview != null) activeBeforePreview.setImageURI(selectedBeforePhoto);
                    suggestHazardCategory(selectedBeforePhoto);
                }
                pendingBeforeCameraUri = null;
            });

    private final ActivityResultLauncher<Uri> afterCameraCapture =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (Boolean.TRUE.equals(success) && pendingAfterCameraUri != null) {
                    selectedAfterPhoto = pendingAfterCameraUri;
                    if (activeAfterPreview != null) activeAfterPreview.setImageURI(selectedAfterPhoto);
                }
                pendingAfterCameraUri = null;
            });

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (Boolean.TRUE.equals(granted) && pendingCameraBefore != null) {
                    boolean before = pendingCameraBefore;
                    pendingCameraBefore = null;
                    launchCamera(before);
                } else {
                    pendingCameraBefore = null;
                    showToast("Camera permission is required to take a photo.");
                }
            });

    public EcoWatchFragment() {
        // Required empty public constructor.
    }

    private SessionManager session() {
        return new SessionManager(requireContext());
    }

    private String getCurrentUserId() {
        if (!isAdded()) return null;
        String uid = session().getUserId();
        return (uid == null || uid.trim().isEmpty()) ? null : uid.trim();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        locationClient = LocationServices.getFusedLocationProviderClient(requireActivity());
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_eco_watch, container, false);
        reportsLayout = view.findViewById(R.id.layout_reports);
        progressBar = view.findViewById(R.id.progress_reports);
        emptyText = view.findViewById(R.id.text_empty_reports);

        view.findViewById(R.id.button_add_report).setOnClickListener(v -> showCreateReportDialog());
        view.findViewById(R.id.button_open_reports).setOnClickListener(v -> {
            showingMyReports = false;
            loadReports();
        });
        view.findViewById(R.id.button_my_reports).setOnClickListener(v -> {
            showingMyReports = true;
            loadReports();
        });
        loadReports();
        requestLocationIfNeeded();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (reportsLayout != null) loadReports();
    }

    private void requestLocationIfNeeded() {
        if (!isAdded()) return;
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            fetchLastLocation();
        } else {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
        }
    }

    private void fetchLastLocation() {
        if (!isAdded()) return;
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        locationClient.getLastLocation().addOnSuccessListener(location -> {
            if (!isAdded()) return;
            lastLocation = location;
        });
    }

    private void loadReports() {
        if (reportsLayout == null || !isAdded()) return;
        setLoading(true);
        Query query = db.collection(COLLECTION_REPORTS);
        if (showingMyReports) {
            String uid = getCurrentUserId();
            if (uid == null) {
                setLoading(false);
                renderReports(new ArrayList<>());
                showToast("Please log in to view your reports.");
                return;
            }
            query = query.whereEqualTo("reporterId", uid);
        }
        query.orderBy("createdAt", Query.Direction.DESCENDING).limit(50).get()
                .addOnSuccessListener(snapshot -> {
                    if (!isAdded()) return;
                    setLoading(false);
                    renderReports(snapshot.getDocuments());
                })
                .addOnFailureListener(firstError -> {
                    if (!isAdded()) return;
                    Query fallback = db.collection(COLLECTION_REPORTS);
                    if (showingMyReports) {
                        String uid = getCurrentUserId();
                        if (uid != null) fallback = fallback.whereEqualTo("reporterId", uid);
                    }
                    fallback.limit(50).get()
                            .addOnSuccessListener(snapshot -> {
                                if (!isAdded()) return;
                                setLoading(false);
                                renderReports(snapshot.getDocuments());
                            })
                            .addOnFailureListener(error -> {
                                if (!isAdded()) return;
                                setLoading(false);
                                showToast("Unable to load reports: " + error.getLocalizedMessage());
                            });
                });
    }

    private void renderReports(List<DocumentSnapshot> documents) {
        if (!isAdded() || reportsLayout == null || emptyText == null) return;
        reportsLayout.removeAllViews();
        emptyText.setVisibility(documents.isEmpty() ? View.VISIBLE : View.GONE);
        for (DocumentSnapshot document : documents) {
            reportsLayout.addView(createReportCard(document));
        }
    }

    private View createReportCard(DocumentSnapshot document) {
        Map<String, Object> data = document.getData();
        if (data == null) data = new HashMap<>();

        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setElevation(dp(2));

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(16));
        card.setBackground(background);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.setMargins(0, 0, 0, dp(14));
        card.setLayoutParams(cardParams);

        boolean isEscalated = Boolean.TRUE.equals(data.get("isEscalated"));
        String statusValue = value(data, "status", "Open");

        LinearLayout topRow = new LinearLayout(requireContext());
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView statusBadge = textView(statusValue, 12, statusColor(statusValue));
        statusBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        statusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.rgb(232, 241, 233));
        badgeBg.setCornerRadius(dp(8));
        statusBadge.setBackground(badgeBg);
        topRow.addView(statusBadge);

        if (isEscalated) {
            TextView escalatedTag = textView("  ⚠ Escalated to "
                    + value(data, "assignedDepartment", "UM Unit"), 12, Color.rgb(198, 40, 40));
            escalatedTag.setTypeface(null, android.graphics.Typeface.BOLD);
            topRow.addView(escalatedTag);
        }
        card.addView(topRow);

        // Title
        TextView title = textView(value(data, "hazardCategory", "Environmental issue"), 18,
                Color.rgb(27, 94, 32));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(0, dp(8), 0, 0);
        card.addView(title);

        // Description
        TextView description = textView(value(data, "description", "No description provided."), 14,
                Color.rgb(80, 80, 80));
        description.setPadding(0, dp(4), 0, 0);
        card.addView(description);

        LinearLayout infoBox = new LinearLayout(requireContext());
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable infoBg = new GradientDrawable();
        infoBg.setColor(Color.rgb(241, 246, 241));
        infoBg.setCornerRadius(dp(10));
        infoBox.setBackground(infoBg);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
        infoParams.setMargins(0, dp(10), 0, 0);
        infoBox.setLayoutParams(infoParams);

        infoBox.addView(textView("📍 " + value(data, "locationName", "UM campus"), 13, Color.DKGRAY));
        TextView metadata = textView("Severity: " + value(data, "severity", "Medium") + "  •  "
                + formatTimestamp(data.get("createdAt")), 12, Color.rgb(100, 100, 100));
        metadata.setPadding(0, dp(2), 0, 0);
        infoBox.addView(metadata);
        TextView dept = textView("Unit: " + value(data, "assignedDepartment", "Pending assignment"),
                12, Color.rgb(100, 100, 100));
        dept.setPadding(0, dp(2), 0, 0);
        infoBox.addView(dept);
        card.addView(infoBox);

        // Action buttons
        LinearLayout actions = new LinearLayout(requireContext());
        actions.setGravity(Gravity.END);
        String uid = getCurrentUserId();
        String claimedBy = value(data, "claimedBy", "");

        // FR 2.3: Only non-escalated Open tasks can be claimed by peer students
        if (!isEscalated && "Open".equalsIgnoreCase(statusValue) && uid != null
                && !uid.equals(value(data, "reporterId", ""))) {
            Button claim = smallButton("Claim task");
            claim.setOnClickListener(v -> claimReport(document.getId()));
            actions.addView(claim);
        }
        if ("Claimed".equalsIgnoreCase(statusValue) && uid != null && uid.equals(claimedBy)) {
            Button resolve = smallButton("Submit resolution");
            resolve.setOnClickListener(v -> showResolveDialog(document.getId()));
            actions.addView(resolve);
        }
        if (actions.getChildCount() > 0) {
            actions.setPadding(0, dp(10), 0, 0);
            card.addView(actions);
        }

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> showReportDetails(document));
        return card;
    }

    private void showReportDetails(DocumentSnapshot document) {
        Map<String, Object> data = document.getData();
        if (data == null) data = new HashMap<>();

        android.widget.ScrollView scrollView = new android.widget.ScrollView(requireContext());
        LinearLayout content = dialogContainer();
        content.setPadding(dp(20), dp(20), dp(20), dp(8));

        String statusValue = value(data, "status", "Open");
        boolean isEscalated = Boolean.TRUE.equals(data.get("isEscalated"));

        // Status pill
        LinearLayout topRow = new LinearLayout(requireContext());
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView statusBadge = textView(statusValue, 12, statusColor(statusValue));
        statusBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        statusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.rgb(232, 241, 233));
        badgeBg.setCornerRadius(dp(8));
        statusBadge.setBackground(badgeBg);
        topRow.addView(statusBadge);

        if (isEscalated) {
            TextView escalatedTag = textView("  ⚠ Escalated", 12, Color.rgb(198, 40, 40));
            escalatedTag.setTypeface(null, android.graphics.Typeface.BOLD);
            topRow.addView(escalatedTag);
        }
        content.addView(topRow);

        // Title
        TextView title = textView(value(data, "hazardCategory", "Environmental issue"), 20,
                Color.rgb(27, 94, 32));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(0, dp(10), 0, 0);
        content.addView(title);

        // Description
        TextView desc = textView(value(data, "description", "No description provided."), 14,
                Color.rgb(80, 80, 80));
        desc.setPadding(0, dp(6), 0, 0);
        content.addView(desc);

        // Tinted info box
        LinearLayout infoBox = new LinearLayout(requireContext());
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable infoBg = new GradientDrawable();
        infoBg.setColor(Color.rgb(241, 246, 241));
        infoBg.setCornerRadius(dp(12));
        infoBox.setBackground(infoBg);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
        infoParams.setMargins(0, dp(12), 0, dp(4));
        infoBox.setLayoutParams(infoParams);

        infoBox.addView(textView("📍 " + value(data, "locationName", "UM campus"), 13, Color.DKGRAY));
        TextView severity = textView("Severity: " + value(data, "severity", "Medium") + "  •  "
                + formatTimestamp(data.get("createdAt")), 12, Color.rgb(100, 100, 100));
        severity.setPadding(0, dp(3), 0, 0);
        infoBox.addView(severity);
        TextView dept = textView("Unit: " + value(data, "assignedDepartment", "Pending assignment"),
                12, Color.rgb(100, 100, 100));
        dept.setPadding(0, dp(3), 0, 0);
        infoBox.addView(dept);
        content.addView(infoBox);

        addPhotoToDetails(content, "Reported photo", data.get("photoBase64"));
        addPhotoToDetails(content, "Resolution photo", data.get("afterPhotoBase64"));

        scrollView.addView(content);

        new AlertDialog.Builder(requireContext())
                .setView(scrollView)
                .setPositiveButton("Close", null)
                .show();
    }

    private void addPhotoToDetails(LinearLayout content, String label, Object encodedValue) {
        if (encodedValue == null || encodedValue.toString().trim().isEmpty()) return;
        TextView labelView = textView(label, 13, Color.DKGRAY);
        labelView.setPadding(0, dp(14), 0, dp(4));
        content.addView(labelView);
        ImageView image = imagePreview();
        image.setImageBitmap(decodeBase64Image(encodedValue.toString()));
        content.addView(image);
    }

    private void showCreateReportDialog() {
        if (getCurrentUserId() == null) {
            showToast("Please log in before submitting a report.");
            return;
        }

        selectedBeforePhoto = null;
        lastAiSuggestion = "";

        android.widget.ScrollView scrollView = new android.widget.ScrollView(requireContext());
        LinearLayout form = dialogContainer();
        form.setPadding(dp(20), dp(20), dp(20), dp(8));

        TextView heading = textView("Report an environmental issue", 20, Color.rgb(27, 94, 32));
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        form.addView(heading);

        TextView subtitle = textView("Attach a clear photo so AI can suggest the hazard category.",
                13, Color.rgb(100, 100, 100));
        subtitle.setPadding(0, dp(4), 0, dp(12));
        form.addView(subtitle);

        ImageView preview = imagePreview();
        activeBeforePreview = preview;
        form.addView(preview);

        // Side-by-side photo buttons
        LinearLayout photoButtons = new LinearLayout(requireContext());
        photoButtons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.setMargins(0, dp(10), 0, dp(4));
        photoButtons.setLayoutParams(rowParams);

        Button choosePhoto = dialogOutlinedButton("Gallery");
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        leftParams.setMarginEnd(dp(6));
        choosePhoto.setLayoutParams(leftParams);
        choosePhoto.setOnClickListener(v -> beforePhotoPicker.launch("image/*"));
        photoButtons.addView(choosePhoto);

        Button takePhoto = dialogOutlinedButton("Camera");
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        rightParams.setMarginStart(dp(6));
        takePhoto.setLayoutParams(rightParams);
        takePhoto.setOnClickListener(v -> requestCameraCapture(true));
        photoButtons.addView(takePhoto);
        form.addView(photoButtons);

        Spinner categorySpinner = spinner(new String[]{
                "Overflowing bin", "Clogged drain", "Water leakage", "Fallen tree", "Other"
        });
        activeCategorySpinner = categorySpinner;
        form.addView(labelled("Hazard category", categorySpinner));

        Spinner severitySpinner = spinner(new String[]{"Low", "Medium", "High"});
        form.addView(labelled("Severity", severitySpinner));

        Spinner departmentSpinner = spinner(new String[]{"Pending assignment", "JPPHB", "Keselamatan"});
        form.addView(labelled("Responsible UM unit (for severe hazards)", departmentSpinner));

        EditText locationInput = editText("Location (e.g. KK12 cafeteria)");
        LinearLayout.LayoutParams locParams = new LinearLayout.LayoutParams(-1, -2);
        locParams.setMargins(0, dp(12), 0, dp(6));
        locationInput.setLayoutParams(locParams);
        form.addView(locationInput);

        Button useLocation = dialogOutlinedButton("Use my current location");
        useLocation.setOnClickListener(v -> {
            requestLocationIfNeeded();
            if (lastLocation != null) {
                locationInput.setText(String.format(Locale.US,
                        "UM campus (%.5f, %.5f)", lastLocation.getLatitude(), lastLocation.getLongitude()));
            } else {
                showToast("Location is not available yet. You can enter the place manually.");
            }
        });
        form.addView(useLocation);

        EditText descriptionInput = editText("Describe what you observed");
        descriptionInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        descriptionInput.setMinLines(3);
        descriptionInput.setMaxLines(5);
        descriptionInput.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.setMargins(0, dp(12), 0, dp(4));
        descriptionInput.setLayoutParams(descParams);
        form.addView(descriptionInput);

        scrollView.addView(form);

        createDialog = new AlertDialog.Builder(requireContext())
                .setView(scrollView)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Submit report", null)
                .create();
        createDialog.setOnShowListener(dialog -> createDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> submitReport(categorySpinner, severitySpinner, departmentSpinner,
                        locationInput, descriptionInput)));
        createDialog.setOnDismissListener(dialog -> {
            activeBeforePreview = null;
            activeCategorySpinner = null;
            createDialog = null;
        });
        createDialog.show();
    }

    private void submitReport(Spinner categorySpinner, Spinner severitySpinner, Spinner departmentSpinner,
                              EditText locationInput, EditText descriptionInput) {
        String uid = getCurrentUserId();
        if (uid == null) {
            showToast("Please log in before submitting a report.");
            return;
        }
        if (selectedBeforePhoto == null) {
            showToast("Please attach a photo of the issue.");
            return;
        }
        String location = locationInput.getText().toString().trim();
        String description = descriptionInput.getText().toString().trim();
        if (location.isEmpty() || description.isEmpty()) {
            showToast("Please provide a location and description.");
            return;
        }

        String selectedCategory = categorySpinner.getSelectedItem().toString();
        String selectedSeverity = severitySpinner.getSelectedItem().toString();
        String selectedDept = departmentSpinner.getSelectedItem().toString();

        // FR 2.4: Auto-flag severe hazards for official department escalation
        boolean isEscalated = "High".equalsIgnoreCase(selectedSeverity)
                || "Fallen tree".equalsIgnoreCase(selectedCategory);
        if (isEscalated && "Pending assignment".equalsIgnoreCase(selectedDept)) {
            selectedDept = "Fallen tree".equalsIgnoreCase(selectedCategory) ? "Keselamatan" : "JPPHB";
        }
        final String finalDept = selectedDept;

        if (createDialog != null) {
            createDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        }

        encodeImageToBase64Async(selectedBeforePhoto, encoded -> saveReport(
                uid, location, description, selectedCategory, selectedSeverity, finalDept,
                isEscalated, encoded));
    }

    private void saveReport(String uid, String location, String description, String selectedCategory,
                            String selectedSeverity, String finalDept, boolean isEscalated,
                            String photoBase64) {
        if (!isAdded()) return;
        if (photoBase64 == null || photoBase64.isEmpty()) {
            if (createDialog != null) createDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            showToast("Could not read the selected photo.");
            return;
        }

        String reportId = db.collection(COLLECTION_REPORTS).document().getId();
        Map<String, Object> report = new HashMap<>();
        report.put("reporterId", uid);
        report.put("reporterName", session().getUserName());
        report.put("photoBase64", photoBase64);
        report.put("locationName", location);
        report.put("description", description);
        report.put("hazardCategory", selectedCategory);
        report.put("aiSuggestedCategory", lastAiSuggestion.isEmpty() ? "Manual" : lastAiSuggestion);
        report.put("severity", selectedSeverity);
        report.put("isEscalated", isEscalated);
        report.put("assignedDepartment", finalDept);
        report.put("status", isEscalated ? "Escalated" : "Open");
        report.put("claimedBy", "");
        report.put("reportPointsAwarded", false);
        report.put("createdAt", Timestamp.now());
        report.put("updatedAt", Timestamp.now());
        if (lastLocation != null) {
            report.put("latitude", lastLocation.getLatitude());
            report.put("longitude", lastLocation.getLongitude());
        }

        db.collection(COLLECTION_REPORTS).document(reportId).set(report)
                .addOnSuccessListener(unused -> {
                    if (!isAdded()) return;
                    awardReportPointsOnce(reportId, uid);
                    if (createDialog != null && createDialog.isShowing()) createDialog.dismiss();
                    showToast((isEscalated
                            ? "Severe hazard flagged and routed to " + finalDept + ". "
                            : "Report submitted successfully. ") + "+" + REPORT_POINTS_REWARD + " EcoPoints.");
                    loadReports();
                })
                .addOnFailureListener(error -> {
                    if (!isAdded()) return;
                    if (createDialog != null && createDialog.isShowing()) {
                        createDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    }
                    showToast("Could not save report: " + error.getLocalizedMessage());
                });
    }

    private void suggestHazardCategory(Uri photoUri) {
        if (!isAdded()) return;
        try {
            InputImage image = InputImage.fromFilePath(requireContext(), photoUri);
            ImageLabeler labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS);
            labeler.process(image)
                    .addOnSuccessListener(labels -> {
                        if (!isAdded()) return;
                        String suggestion = categoryFromLabels(labels);
                        lastAiSuggestion = suggestion;
                        if (activeCategorySpinner != null) {
                            String[] categories = {
                                    "Overflowing bin", "Clogged drain", "Water leakage", "Fallen tree", "Other"
                            };
                            for (int i = 0; i < categories.length; i++) {
                                if (categories[i].equals(suggestion)) {
                                    activeCategorySpinner.setSelection(i);
                                    break;
                                }
                            }
                        }
                        showToast("AI suggestion: " + suggestion + ". Please review it before submitting.");
                    })
                    .addOnFailureListener(error -> {
                        if (!isAdded()) return;
                        showToast("AI suggestion unavailable; choose manually.");
                    })
                    .addOnCompleteListener(task -> labeler.close());
        } catch (Exception error) {
            showToast("AI suggestion unavailable; choose manually.");
        }
    }

    private String categoryFromLabels(List<ImageLabel> labels) {
        for (ImageLabel label : labels) {
            String text = label.getText().toLowerCase(Locale.US);
            if (containsAny(text, "trash", "garbage", "litter", "bin", "waste")) return "Overflowing bin";
            if (containsAny(text, "drain", "gutter", "sewer")) return "Clogged drain";
            if (containsAny(text, "water", "pipe", "faucet", "plumbing", "liquid")) return "Water leakage";
            if (containsAny(text, "tree", "wood", "branch")) return "Fallen tree";
        }
        return "Other";
    }

    private boolean containsAny(String value, String... options) {
        for (String option : options) {
            if (value.contains(option)) return true;
        }
        return false;
    }

    private void claimReport(String reportId) {
        String uid = getCurrentUserId();
        if (uid == null) {
            showToast("Please log in to claim a task.");
            return;
        }
        DocumentReference reportRef = db.collection(COLLECTION_REPORTS).document(reportId);
        db.runTransaction(transaction -> {
                    DocumentSnapshot snapshot = transaction.get(reportRef);
                    Map<String, Object> existing = snapshot.getData() == null
                            ? new HashMap<>() : snapshot.getData();
                    String currentStatus = value(existing, "status", "Open");
                    if (!"Open".equalsIgnoreCase(currentStatus)) {
                        throw new IllegalStateException("This report has already been claimed, escalated, or resolved.");
                    }
                    Map<String, Object> update = new HashMap<>();
                    update.put("claimedBy", uid);
                    update.put("status", "Claimed");
                    update.put("updatedAt", Timestamp.now());
                    transaction.update(reportRef, update);
                    return null;
                })
                .addOnSuccessListener(unused -> {
                    if (!isAdded()) return;
                    showToast("Task claimed. Upload an after photo when resolved.");
                    loadReports();
                })
                .addOnFailureListener(error -> {
                    if (!isAdded()) return;
                    showToast("Could not claim task: " +
                            (error.getLocalizedMessage() == null ? "It may already be claimed." : error.getLocalizedMessage()));
                });
    }

    private void showResolveDialog(String reportId) {
        selectedAfterPhoto = null;
        LinearLayout form = dialogContainer();
        TextView heading = textView("Submit resolution proof", 20, Color.rgb(27, 94, 32));
        heading.setTypeface(null, android.graphics.Typeface.BOLD);
        form.addView(heading);

        ImageView preview = imagePreview();
        activeAfterPreview = preview;
        form.addView(preview);

        Button choosePhoto = dialogButton("Choose after photo");
        choosePhoto.setOnClickListener(v -> afterPhotoPicker.launch("image/*"));
        form.addView(choosePhoto);
        Button takePhoto = dialogButton("Take after photo with camera");
        takePhoto.setOnClickListener(v -> requestCameraCapture(false));
        form.addView(takePhoto);

        EditText note = editText("What did you do to resolve it?");
        note.setMinLines(3);
        note.setGravity(Gravity.TOP | Gravity.START);
        form.addView(note);

        resolveDialog = new AlertDialog.Builder(requireContext())
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Submit proof", null)
                .create();
        resolveDialog.setOnShowListener(dialog -> resolveDialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> submitResolution(reportId, note)));
        resolveDialog.setOnDismissListener(dialog -> {
            activeAfterPreview = null;
            resolveDialog = null;
        });
        resolveDialog.show();
    }

    private void submitResolution(String reportId, EditText note) {
        String uid = getCurrentUserId();
        if (uid == null || selectedAfterPhoto == null || note.getText().toString().trim().isEmpty()) {
            showToast("Please provide an after photo and resolution note.");
            return;
        }
        if (resolveDialog != null) {
            resolveDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        }

        encodeImageToBase64Async(selectedAfterPhoto, encoded -> saveResolution(
                reportId, uid, note.getText().toString().trim(), encoded));
    }

    private void saveResolution(String reportId, String uid, String resolutionNote,
                                String afterPhotoBase64) {
        if (!isAdded()) return;
        if (afterPhotoBase64 == null || afterPhotoBase64.isEmpty()) {
            if (resolveDialog != null) resolveDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            showToast("Could not read the selected photo.");
            return;
        }
        DocumentReference reportRef = db.collection(COLLECTION_REPORTS).document(reportId);
        db.runTransaction(transaction -> {
                        DocumentSnapshot snapshot = transaction.get(reportRef);
                        Map<String, Object> existing = snapshot.getData() == null
                                ? new HashMap<>() : snapshot.getData();
                        String currentStatus = value(existing, "status", "Open");
                        String claimedBy = value(existing, "claimedBy", "");
                        if (!"Claimed".equalsIgnoreCase(currentStatus) || !uid.equals(claimedBy)) {
                            throw new IllegalStateException("Only the current task owner can resolve this report.");
                        }
                        Map<String, Object> update = new HashMap<>();
                        update.put("afterPhotoBase64", afterPhotoBase64);
                        update.put("resolutionNote", resolutionNote);
                        update.put("status", "Resolved");
                        update.put("resolvedBy", uid);
                        update.put("resolvedAt", Timestamp.now());
                        update.put("updatedAt", Timestamp.now());
                        update.put("pointsAwarded", false);
                        transaction.update(reportRef, update);
                        return true;
                    })
                    .addOnSuccessListener(unused -> {
                        if (!isAdded()) return;
                        awardResolutionPointsOnce(reportId, uid);
                        if (resolveDialog != null && resolveDialog.isShowing()) {
                            resolveDialog.dismiss();
                        }
                        showToast("Resolution submitted. You earned " + RESOLUTION_POINTS_REWARD + " EcoPoints.");
                        loadReports();
                    })
                    .addOnFailureListener(error -> {
                        if (!isAdded()) return;
                        if (resolveDialog != null && resolveDialog.isShowing()) {
                            resolveDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        }
                        showToast("Could not update report: " + error.getLocalizedMessage());
                    });
    }

    private void requestCameraCapture(boolean beforePhoto) {
        if (!isAdded()) return;
        pendingCameraBefore = beforePhoto;
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            pendingCameraBefore = null;
            launchCamera(beforePhoto);
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void launchCamera(boolean beforePhoto) {
        Uri outputUri = createCameraUri();
        if (outputUri == null) {
            showToast("Unable to prepare a camera photo.");
            return;
        }
        if (beforePhoto) {
            pendingBeforeCameraUri = outputUri;
            beforeCameraCapture.launch(outputUri);
        } else {
            pendingAfterCameraUri = outputUri;
            afterCameraCapture.launch(outputUri);
        }
    }

    private Uri createCameraUri() {
        try {
            File photoFile = File.createTempFile("eco_watch_", ".jpg", requireContext().getCacheDir());
            return FileProvider.getUriForFile(requireContext(),
                    requireContext().getPackageName() + ".fileprovider", photoFile);
        } catch (IOException | IllegalArgumentException error) {
            return null;
        }
    }

    private void awardResolutionPointsOnce(String reportId, String uid) {
        DocumentReference reportRef = db.collection(COLLECTION_REPORTS).document(reportId);
        db.runTransaction(transaction -> {
                    DocumentSnapshot snapshot = transaction.get(reportRef);
                    Map<String, Object> data = snapshot.getData() == null
                            ? new HashMap<>() : snapshot.getData();
                    if (Boolean.TRUE.equals(data.get("pointsAwarded"))) return false;
                    transaction.update(reportRef, "pointsAwarded", true);
                    return true;
                })
                .addOnSuccessListener(shouldAward -> {
                    if (Boolean.TRUE.equals(shouldAward)) {
                        EcoPointManager.awardPoints(uid, RESOLUTION_POINTS_REWARD,
                                "EcoWatch", "Resolved an environmental report");
                    }
                });
    }

    private void awardReportPointsOnce(String reportId, String uid) {
        DocumentReference reportRef = db.collection(COLLECTION_REPORTS).document(reportId);
        db.runTransaction(transaction -> {
                    DocumentSnapshot snapshot = transaction.get(reportRef);
                    Map<String, Object> data = snapshot.getData() == null
                            ? new HashMap<>() : snapshot.getData();
                    if (Boolean.TRUE.equals(data.get("reportPointsAwarded"))) return false;
                    transaction.update(reportRef, "reportPointsAwarded", true);
                    return true;
                })
                .addOnSuccessListener(shouldAward -> {
                    if (Boolean.TRUE.equals(shouldAward)) {
                        EcoPointManager.awardPoints(uid, REPORT_POINTS_REWARD,
                                "EcoWatch", "Submitted an environmental report");
                    }
                });
    }

    private interface ImageEncodingCallback {
        void onEncoded(String encoded);
    }

    private void encodeImageToBase64Async(Uri imageUri, ImageEncodingCallback callback) {
        new Thread(() -> {
            String encoded = "";
            try {
                encoded = encodeImageToBase64(imageUri);
            } catch (IOException | IllegalArgumentException ignored) {
                // The UI callback displays a user-friendly error message.
            }
            String result = encoded;
            if (isAdded()) {
                requireActivity().runOnUiThread(() -> callback.onEncoded(result));
            }
        }, "eco-watch-image-encoder").start();
    }

    @WorkerThread
    private String encodeImageToBase64(Uri imageUri) throws IOException {
        Bitmap bitmap;
        try (InputStream input = requireContext().getContentResolver().openInputStream(imageUri)) {
            bitmap = BitmapFactory.decodeStream(input);
        }
        if (bitmap == null) return "";
        int maxDimension = 800;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (Math.max(width, height) > maxDimension) {
            float scale = maxDimension / (float) Math.max(width, height);
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.round(width * scale),
                    Math.round(height * scale), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int quality = 72;
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output);
        // Firestore documents are limited to 1 MiB; keep the encoded photo safely below that limit.
        while (output.size() > 250_000 && quality > 30) {
            output.reset();
            quality -= 7;
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output);
        }
        bitmap.recycle();
        return "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
    }

    private Bitmap decodeBase64Image(String encoded) {
        int comma = encoded.indexOf(',');
        String payload = comma >= 0 ? encoded.substring(comma + 1) : encoded;
        byte[] bytes = Base64.decode(payload, Base64.DEFAULT);
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
    }

    private LinearLayout dialogContainer() {
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setBackgroundColor(Color.WHITE);
        form.setPadding(dp(20), dp(14), dp(20), dp(8));
        return form;
    }

    private ImageView imagePreview() {
        ImageView image = new ImageView(requireContext());
        image.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(160)));
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(241, 246, 241));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.rgb(180, 210, 185));
        image.setBackground(bg);
        image.setClipToOutline(true);
        image.setContentDescription("Photo preview");
        image.setImageResource(android.R.drawable.ic_menu_camera);
        return image;
    }

    private Spinner spinner(String[] values) {
        Spinner spinner = new Spinner(requireContext());
        spinner.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item,
                Arrays.asList(values)));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(245, 248, 245));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.rgb(200, 220, 204));
        spinner.setBackground(bg);
        spinner.setPadding(dp(6), dp(2), dp(6), dp(2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(44));
        params.setMargins(0, dp(4), 0, 0);
        spinner.setLayoutParams(params);
        return spinner;
    }

    private LinearLayout labelled(String label, View input) {
        LinearLayout group = new LinearLayout(requireContext());
        group.setOrientation(LinearLayout.VERTICAL);
        TextView labelView = textView(label, 12, Color.rgb(27, 94, 32));
        labelView.setTypeface(null, android.graphics.Typeface.BOLD);
        labelView.setPadding(0, dp(12), 0, 0);
        group.addView(labelView);
        group.addView(input);
        return group;
    }

    private EditText editText(String hint) {
        EditText input = new EditText(requireContext());
        input.setHint(hint);
        input.setTextSize(14);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.rgb(190, 210, 194));
        input.setBackground(bg);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return input;
    }

    private Button dialogButton(String text) {
        Button button = new Button(requireContext());
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(46, 125, 50));
        bg.setCornerRadius(dp(10));
        button.setBackground(bg);
        return button;
    }

    private Button dialogOutlinedButton(String text) {
        Button button = new Button(requireContext());
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(Color.rgb(27, 94, 32));
        button.setTextSize(13);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.rgb(46, 125, 50));
        button.setBackground(bg);
        return button;
    }

    private Button smallButton(String text) {
        Button button = dialogButton(text);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(dp(6), 0, 0, 0);
        button.setLayoutParams(params);
        return button;
    }

    private TextView textView(String text, int size, int color) {
        TextView view = new TextView(requireContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void setLoading(boolean loading) {
        if (progressBar != null) progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (reportsLayout != null) reportsLayout.setAlpha(loading ? 0.55f : 1f);
    }

    private int statusColor(String status) {
        if ("Resolved".equalsIgnoreCase(status)) return Color.rgb(46, 125, 50);
        if ("Escalated".equalsIgnoreCase(status)) return Color.rgb(198, 40, 40);
        if ("Claimed".equalsIgnoreCase(status)) return Color.rgb(180, 83, 9);
        return Color.rgb(70, 85, 75);
    }

    private String value(Map<String, Object> data, String key, String fallback) {
        Object value = data.get(key);
        return value == null || value.toString().trim().isEmpty() ? fallback : value.toString();
    }

    private String formatTimestamp(Object raw) {
        if (raw instanceof Timestamp) {
            return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(((Timestamp) raw).toDate());
        }
        if (raw instanceof Date) {
            return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format((Date) raw);
        }
        return "Recently";
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showToast(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
    }
}
