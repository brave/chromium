// Copyright 2026 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

package org.chromium.chrome.browser.sync.ui;

import static org.chromium.build.NullUtil.assumeNonNull;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.MainThread;

import org.chromium.base.ThreadUtils;
import org.chromium.build.annotations.NullMarked;
import org.chromium.chrome.browser.sync.R;
import org.chromium.chrome.browser.sync.SyncSettingsUtils;
import org.chromium.components.browser_ui.util.CustomTabLauncher;
import org.chromium.components.sync.SyncService;
import org.chromium.ui.modaldialog.DialogDismissalCause;
import org.chromium.ui.modaldialog.ModalDialogManager;
import org.chromium.ui.modaldialog.ModalDialogManager.ModalDialogType;
import org.chromium.ui.modaldialog.ModalDialogProperties;
import org.chromium.ui.modaldialog.ModalDialogProperties.ButtonType;
import org.chromium.ui.modaldialog.ModalDialogProperties.Controller;
import org.chromium.ui.modelutil.PropertyModel;
import org.chromium.ui.text.SpanApplier;
import org.chromium.ui.text.SpanApplier.SpanInfo;

/** Modal dialog to ask the user to enter their sync passphrase. */
@NullMarked
public class PassphraseDialog implements SyncService.SyncStateChangedListener {
    private final Context mContext;
    private final SyncService mSyncService;
    private final ModalDialogManager mModalDialogManager;
    private final CustomTabLauncher mCustomTabLauncher;
    private final PropertyModel mModel;
    private final EditText mPassphraseEditText;
    private final TextView mVerifyingTextView;
    private final Drawable mOriginalBackground;
    private final Drawable mErrorBackground;

    /**
     * Shows the dialog asking the user to enter their sync passphrase.
     *
     * @param context {@link Context} for inflating views and resolving resources.
     * @param syncService {@link SyncService} for observing sync state.
     * @param modalDialogManager The {@link ModalDialogManager} used to display the dialog.
     * @param customTabLauncher {@link CustomTabLauncher} to launch custom tabs.
     */
    @MainThread
    public static void show(
            Context context,
            SyncService syncService,
            ModalDialogManager modalDialogManager,
            CustomTabLauncher customTabLauncher) {
        ThreadUtils.assertOnUiThread();
        if (!shouldDismissDialog(syncService)) {
            new PassphraseDialog(context, syncService, modalDialogManager, customTabLauncher);
        }
    }

    private PassphraseDialog(
            Context context,
            SyncService syncService,
            ModalDialogManager modalDialogManager,
            CustomTabLauncher customTabLauncher) {
        mContext = context;
        mSyncService = syncService;
        mModalDialogManager = modalDialogManager;
        mCustomTabLauncher = customTabLauncher;

        View view = LayoutInflater.from(mContext).inflate(R.layout.sync_enter_passphrase, null);

        TextView promptText = view.findViewById(R.id.prompt_text);
        promptText.setText(getPromptText());

        TextView resetText = view.findViewById(R.id.reset_text);
        resetText.setText(getResetText());
        resetText.setMovementMethod(LinkMovementMethod.getInstance());
        resetText.setVisibility(View.VISIBLE);

        mVerifyingTextView = view.findViewById(R.id.verifying);

        mPassphraseEditText = view.findViewById(R.id.passphrase);
        mPassphraseEditText.setOnEditorActionListener(
                (TextView _, int actionId, KeyEvent _) -> {
                    if (actionId == EditorInfo.IME_ACTION_NEXT) {
                        handleSubmit();
                    }
                    return false;
                });

        // Create a new background Drawable for the passphrase EditText to use when the user has
        // entered an invalid potential password.
        // https://crbug.com/41248831 was caused by modifying the Drawable from getBackground()
        // without taking a copy.
        mOriginalBackground = mPassphraseEditText.getBackground();
        mErrorBackground = assumeNonNull(mOriginalBackground.getConstantState()).newDrawable();
        mErrorBackground
                .mutate()
                .setColorFilter(
                        mContext.getColor(R.color.input_underline_error_color),
                        PorterDuff.Mode.SRC_IN);

        mModel =
                new PropertyModel.Builder(ModalDialogProperties.ALL_KEYS)
                        .with(
                                ModalDialogProperties.TITLE,
                                mContext.getString(R.string.sync_enter_passphrase_title))
                        .with(
                                ModalDialogProperties.POSITIVE_BUTTON_TEXT,
                                mContext.getString(R.string.submit))
                        .with(
                                ModalDialogProperties.NEGATIVE_BUTTON_TEXT,
                                mContext.getString(R.string.cancel))
                        .with(ModalDialogProperties.CANCEL_ON_TOUCH_OUTSIDE, true)
                        .with(ModalDialogProperties.CUSTOM_VIEW, view)
                        .with(ModalDialogProperties.CONTROLLER, createController())
                        .build();

        mSyncService.addSyncStateChangedListener(this);
        mModalDialogManager.showDialog(mModel, ModalDialogType.APP);
    }

    @Override
    public void syncStateChanged() {
        if (shouldDismissDialog(mSyncService)) {
            mModalDialogManager.dismissDialog(mModel, DialogDismissalCause.UNKNOWN);
        }
    }

    private static boolean shouldDismissDialog(SyncService syncService) {
        return !syncService.isEngineInitialized()
                || syncService.isTrustedVaultKeyRequired()
                || !syncService.isPassphraseRequiredForPreferredDataTypes();
    }

    private Controller createController() {
        return new Controller() {
            @Override
            public void onClick(PropertyModel model, int buttonType) {
                if (buttonType == ButtonType.POSITIVE) {
                    handleSubmit();
                } else if (buttonType == ButtonType.NEGATIVE) {
                    mModalDialogManager.dismissDialog(
                            mModel, DialogDismissalCause.NEGATIVE_BUTTON_CLICKED);
                }
            }

            @Override
            public void onDismiss(PropertyModel model, int dismissalCause) {
                mSyncService.removeSyncStateChangedListener(PassphraseDialog.this);
            }
        };
    }

    private SpannableString getPromptText() {
        String accountName =
                mContext.getString(
                                R.string.sync_account_info,
                                assumeNonNull(mSyncService.getAccountInfo()).getEmail())
                        + "\n\n";
        return new SpannableString(
                accountName + mContext.getString(R.string.sync_enter_passphrase_body_with_email));
    }

    private SpannableString getResetText() {
        return SpanApplier.applySpans(
                mContext.getString(R.string.sync_passphrase_recover),
                new SpanInfo(
                        "BEGIN_LINK",
                        "END_LINK",
                        new ClickableSpan() {
                            @Override
                            public void onClick(View view) {
                                SyncSettingsUtils.openSyncDashboard(mContext, mCustomTabLauncher);
                            }
                        }));
    }

    private void handleSubmit() {
        if (shouldDismissDialog(mSyncService)) {
            mModalDialogManager.dismissDialog(mModel, DialogDismissalCause.UNKNOWN);
            return;
        }

        resetPassphraseBoxColor();
        mVerifyingTextView.setText(R.string.sync_verifying);
        String passphrase = mPassphraseEditText.getText().toString();
        if (!passphrase.isEmpty() && mSyncService.setDecryptionPassphrase(passphrase)) {
            mModalDialogManager.dismissDialog(mModel, DialogDismissalCause.POSITIVE_BUTTON_CLICKED);
        } else {
            invalidPassphrase();
        }
    }

    /** Notify this dialog that the passphrase the user entered is incorrect. */
    private void invalidPassphrase() {
        mVerifyingTextView.setText(R.string.sync_passphrase_incorrect);
        mVerifyingTextView.setTextColor(mContext.getColor(R.color.input_underline_error_color));
        mPassphraseEditText.setBackground(mErrorBackground);
    }

    private void resetPassphraseBoxColor() {
        mPassphraseEditText.setBackground(mOriginalBackground);
    }
}
