package com.um.greenverse.module0_auth;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.FirebaseFirestore;
import com.um.greenverse.MainActivity;
import com.um.greenverse.R;
import com.um.greenverse.core.SessionManager;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class ProfileFragment extends Fragment {

    private static final String DEFAULT_NAME = "UM Student";
    private static final String DEFAULT_COLLEGE = "UM Campus";

    private FirebaseAuth auth;
    private FirebaseFirestore db;

    private EditText editNameInput;
    private EditText editCollegeInput;
    private LinearLayout editProfileForm;
    private ProgressBar progress;

    private TextView nameText;
    private TextView emailText;
    private TextView collegeText;
    private TextView pointsText;
    private TextView avatarText;

    private Button logoutButton;
    private Button editProfileButton;
    private Button saveProfileButton;
    private Button cancelEditButton;
    private Button viewEcoRankButton;

    private String currentName = "";
    private String currentCollege = "";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            ViewGroup container,
            Bundle state
    ) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        editNameInput = view.findViewById(R.id.input_edit_name);
        editCollegeInput = view.findViewById(R.id.input_edit_college);
        editProfileForm = view.findViewById(R.id.edit_profile_form);
        progress = view.findViewById(R.id.progress_auth);

        nameText = view.findViewById(R.id.text_name);
        emailText = view.findViewById(R.id.text_email);
        collegeText = view.findViewById(R.id.text_college);
        pointsText = view.findViewById(R.id.text_points);
        avatarText = view.findViewById(R.id.text_avatar);

        logoutButton = view.findViewById(R.id.button_logout);
        editProfileButton = view.findViewById(R.id.button_edit_profile);
        saveProfileButton = view.findViewById(R.id.button_save_profile);
        cancelEditButton = view.findViewById(R.id.button_cancel_edit);
        viewEcoRankButton = view.findViewById(R.id.button_view_ecorank);

        logoutButton.setOnClickListener(v -> logout());
        editProfileButton.setOnClickListener(v -> showEditForm());
        saveProfileButton.setOnClickListener(v -> saveProfile());
        cancelEditButton.setOnClickListener(v -> hideEditForm());
        viewEcoRankButton.setOnClickListener(v -> goToEcoRank());

        renderCurrentUser();
        return view;
    }

    private void renderCurrentUser() {
        FirebaseUser user = auth.getCurrentUser();

        if (user == null) {
            goToLogin();
            return;
        }

        editProfileForm.setVisibility(View.GONE);
        String email = user.getEmail() == null ? "" : user.getEmail();
        emailText.setText(email);
        setLoading(true);

        db.collection("users")
                .document(user.getUid())
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (!isAdded()) return;

                    if (!snapshot.exists()) {
                        createMissingProfile(user);
                        return;
                    }

                    currentName = getValue(
                            snapshot.getString("displayName"),
                            getValue(
                                    snapshot.getString("name"),
                                    getValue(
                                            snapshot.getString("fullName"),
                                            getValue(user.getDisplayName(), DEFAULT_NAME)
                                    )
                            )
                    );

                    currentCollege = getValue(
                            snapshot.getString("residentialCollege"),
                            getValue(snapshot.getString("college"), DEFAULT_COLLEGE)
                    );

                    Long storedPoints = snapshot.getLong("ecoPoints");
                    long points = storedPoints == null ? 0L : storedPoints;

                    nameText.setText(currentName);
                    emailText.setText(email);
                    collegeText.setText("College: " + currentCollege);
                    pointsText.setText("Eco points: " + points);
                    updateAvatar(currentName);

                    saveSession(user, currentName, currentCollege);
                    setLoading(false);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;

                    setLoading(false);
                    toast("Unable to load profile: " + friendlyError(e));
                });
    }

    private void createMissingProfile(FirebaseUser user) {
        String fullName = getValue(user.getDisplayName(), DEFAULT_NAME);
        String email = user.getEmail() == null ? "" : user.getEmail();
        Timestamp now = Timestamp.now();

        Map<String, Object> profile = new HashMap<>();
        profile.put("userId", user.getUid());
        profile.put("uid", user.getUid());
        profile.put("name", fullName);
        profile.put("college", DEFAULT_COLLEGE);
        profile.put("fullName", fullName);
        profile.put("displayName", fullName);
        profile.put("email", email);
        profile.put("residentialCollege", DEFAULT_COLLEGE);
        profile.put("faculty", "");
        profile.put("profileImageUrl", "");
        profile.put("ecoPoints", 0L);
        profile.put("role", "student");
        profile.put("createdAt", now);
        profile.put("updatedAt", now);

        db.collection("users")
                .document(user.getUid())
                .set(profile)
                .addOnCompleteListener(task -> {
                    if (!isAdded()) return;

                    if (task.isSuccessful()) {
                        renderCurrentUser();
                    } else {
                        setLoading(false);
                        Exception error = task.getException();
                        toast("Unable to create profile: "
                                + (error == null ? "Please try again." : friendlyError(error)));
                    }
                });
    }

    private void showEditForm() {
        editNameInput.setText(currentName);
        editCollegeInput.setText(DEFAULT_COLLEGE.equals(currentCollege) ? "" : currentCollege);
        editProfileForm.setVisibility(View.VISIBLE);
        editProfileButton.setVisibility(View.GONE);
    }

    private void saveProfile() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            goToLogin();
            return;
        }

        String updatedName = editNameInput.getText().toString().trim();
        String rawCollege = editCollegeInput.getText().toString().trim();

        if (TextUtils.isEmpty(updatedName)) {
            editNameInput.setError("Name cannot be empty");
            return;
        }

        String residentialCollege = rawCollege.isEmpty() ? DEFAULT_COLLEGE : rawCollege;

        Map<String, Object> updates = new HashMap<>();
        updates.put("fullName", updatedName);
        updates.put("displayName", updatedName);
        updates.put("name", updatedName);
        updates.put("residentialCollege", residentialCollege);
        updates.put("college", residentialCollege);
        updates.put("updatedAt", Timestamp.now());

        setLoading(true);

        db.collection("users")
                .document(user.getUid())
                .update(updates)
                .addOnSuccessListener(unused -> {
                    if (!isAdded()) return;

                    UserProfileChangeRequest request = new UserProfileChangeRequest.Builder()
                            .setDisplayName(updatedName)
                            .build();

                    user.updateProfile(request)
                            .addOnCompleteListener(profileTask -> {
                                if (!isAdded()) return;

                                currentName = updatedName;
                                currentCollege = residentialCollege;

                                nameText.setText(updatedName);
                                collegeText.setText("College: " + residentialCollege);
                                updateAvatar(updatedName);
                                saveSession(user, updatedName, residentialCollege);

                                setLoading(false);
                                hideEditForm();

                                if (profileTask.isSuccessful()) {
                                    toast("Profile updated successfully.");
                                } else {
                                    toast("Profile saved, but account display name could not be updated.");
                                }
                            });
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;

                    setLoading(false);
                    toast("Profile update failed: " + friendlyError(e));
                });
    }

    private void hideEditForm() {
        editProfileForm.setVisibility(View.GONE);
        editProfileButton.setVisibility(View.VISIBLE);
    }

    private void logout() {
        auth.signOut();
        new SessionManager(requireContext()).clearSession();

        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).updateDrawerGreeting();
        }

        currentName = "";
        currentCollege = "";
        toast("Logged out.");
        goToLogin();
    }

    private void goToEcoRank() {
        androidx.navigation.Navigation.findNavController(requireView())
                .navigate(R.id.ecoRankFragment);
    }

    private void goToLogin() {
        androidx.navigation.Navigation.findNavController(requireView())
                .navigate(R.id.loginFragment);
    }

    private void saveSession(FirebaseUser user, String name, String college) {
        new SessionManager(requireContext())
                .saveUserSession(
                        user.getUid(),
                        name,
                        user.getEmail() == null ? "" : user.getEmail(),
                        college
                );

        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).updateDrawerGreeting();
        }
    }

    private void updateAvatar(String name) {
        if (name != null && !name.trim().isEmpty()) {
            avatarText.setText(name.trim().substring(0, 1).toUpperCase(Locale.ROOT));
        } else {
            avatarText.setText("U");
        }
    }

    private String getValue(String value, String fallback) {
        return TextUtils.isEmpty(value) ? fallback : value;
    }

    private String friendlyError(Exception error) {
        return error.getLocalizedMessage() == null ? "Please try again." : error.getLocalizedMessage();
    }

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        logoutButton.setEnabled(!loading);
        editProfileButton.setEnabled(!loading);
        saveProfileButton.setEnabled(!loading);
        cancelEditButton.setEnabled(!loading);
        if (viewEcoRankButton != null) viewEcoRankButton.setEnabled(!loading);
    }

    private void toast(String message) {
        if (isAdded()) {
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
        }
    }
}