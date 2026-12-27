// Copyright 2026 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

package org.chromium.chrome.browser.sync.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;
import org.mockito.quality.Strictness;
import org.robolectric.Robolectric;

import org.chromium.base.test.BaseRobolectricTestRunner;
import org.chromium.chrome.browser.sync.R;
import org.chromium.components.browser_ui.util.CustomTabLauncher;
import org.chromium.components.signin.test.util.TestAccounts;
import org.chromium.components.sync.SyncService;
import org.chromium.components.sync.SyncService.SyncStateChangedListener;
import org.chromium.ui.modaldialog.DialogDismissalCause;
import org.chromium.ui.modaldialog.ModalDialogManager.ModalDialogType;
import org.chromium.ui.modaldialog.ModalDialogProperties;
import org.chromium.ui.modelutil.PropertyModel;
import org.chromium.ui.test.util.modaldialog.FakeModalDialogManager;

/** Unit tests for {@link PassphraseDialog}. */
@RunWith(BaseRobolectricTestRunner.class)
public class PassphraseDialogTest {
    @Rule
    public final MockitoRule mMockitoRule = MockitoJUnit.rule().strictness(Strictness.STRICT_STUBS);

    @Mock private SyncService mSyncService;
    @Mock private CustomTabLauncher mCustomTabLauncher;
    @Captor private ArgumentCaptor<SyncStateChangedListener> mSyncStateChangedListenerCaptor;

    private Activity mActivity;
    private FakeModalDialogManager mModalDialogManager;

    @Before
    public void setUp() {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mActivity.setTheme(R.style.Theme_BrowserUI_DayNight);
        mModalDialogManager = spy(new FakeModalDialogManager(ModalDialogType.APP));

        when(mSyncService.getAccountInfo()).thenReturn(TestAccounts.ACCOUNT1);
        when(mSyncService.isEngineInitialized()).thenReturn(true);
        when(mSyncService.isPassphraseRequiredForPreferredDataTypes()).thenReturn(true);
    }

    @Test
    public void testShowDialogDisplaysExpectedContent() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);

        PropertyModel model = mModalDialogManager.getShownDialogModel();
        assertNotNull(model);
        assertEquals(
                mActivity.getString(R.string.sync_enter_passphrase_title),
                model.get(ModalDialogProperties.TITLE));
        assertEquals(
                mActivity.getString(R.string.submit),
                model.get(ModalDialogProperties.POSITIVE_BUTTON_TEXT));
        assertEquals(
                mActivity.getString(R.string.cancel),
                model.get(ModalDialogProperties.NEGATIVE_BUTTON_TEXT));
        assertTrue(model.get(ModalDialogProperties.CANCEL_ON_TOUCH_OUTSIDE));

        View customView = model.get(ModalDialogProperties.CUSTOM_VIEW);
        assertNotNull(customView);

        TextView promptText = customView.findViewById(R.id.prompt_text);
        String expectedPrompt =
                mActivity.getString(R.string.sync_account_info, TestAccounts.ACCOUNT1.getEmail())
                        + "\n\n"
                        + mActivity.getString(R.string.sync_enter_passphrase_body_with_email);
        assertEquals(expectedPrompt, promptText.getText().toString());

        TextView resetText = customView.findViewById(R.id.reset_text);
        assertEquals(View.VISIBLE, resetText.getVisibility());
        verify(mSyncService).addSyncStateChangedListener(any());
    }

    @Test
    public void testSubmitValidPassphraseDecryptsAndDismissesDialog() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        verify(mSyncService).addSyncStateChangedListener(mSyncStateChangedListenerCaptor.capture());
        doReturn(true).when(mSyncService).setDecryptionPassphrase("correct_passphrase");

        PropertyModel model = mModalDialogManager.getShownDialogModel();
        View customView = model.get(ModalDialogProperties.CUSTOM_VIEW);
        EditText passphraseEditText = customView.findViewById(R.id.passphrase);
        passphraseEditText.setText("correct_passphrase");
        mModalDialogManager.clickPositiveButton();

        verify(mSyncService).setDecryptionPassphrase("correct_passphrase");
        verify(mModalDialogManager)
                .dismissDialog(model, DialogDismissalCause.POSITIVE_BUTTON_CLICKED);
        assertNull(mModalDialogManager.getShownDialogModel());
        verify(mSyncService)
                .removeSyncStateChangedListener(mSyncStateChangedListenerCaptor.getValue());
    }

    @Test
    public void testSubmitValidPassphraseViaImeActionNextDecryptsAndDismissesDialog() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        PropertyModel model = mModalDialogManager.getShownDialogModel();
        View customView = model.get(ModalDialogProperties.CUSTOM_VIEW);
        EditText passphraseEditText = customView.findViewById(R.id.passphrase);
        passphraseEditText.setText("correct_passphrase");
        doReturn(true).when(mSyncService).setDecryptionPassphrase("correct_passphrase");

        passphraseEditText.onEditorAction(EditorInfo.IME_ACTION_NEXT);

        verify(mSyncService).setDecryptionPassphrase("correct_passphrase");
        verify(mModalDialogManager)
                .dismissDialog(model, DialogDismissalCause.POSITIVE_BUTTON_CLICKED);
        assertNull(mModalDialogManager.getShownDialogModel());
    }

    @Test
    public void testSubmitInvalidPassphraseShowsErrorAndKeepsDialogOpen() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        PropertyModel model = mModalDialogManager.getShownDialogModel();
        View customView = model.get(ModalDialogProperties.CUSTOM_VIEW);
        EditText passphraseEditText = customView.findViewById(R.id.passphrase);
        TextView verifyingTextView = customView.findViewById(R.id.verifying);
        Drawable originalBackground = passphraseEditText.getBackground();

        passphraseEditText.setText("wrong_passphrase");
        mModalDialogManager.clickPositiveButton();

        verify(mSyncService).setDecryptionPassphrase("wrong_passphrase");
        assertNotNull(mModalDialogManager.getShownDialogModel());
        assertEquals(
                mActivity.getString(R.string.sync_passphrase_incorrect),
                verifyingTextView.getText().toString());
        assertEquals(
                mActivity.getColor(R.color.input_underline_error_color),
                verifyingTextView.getCurrentTextColor());
        assertNotSame(originalBackground, passphraseEditText.getBackground());

        // Subsequent valid submission resets the background and dismisses the dialog.
        passphraseEditText.setText("correct_passphrase");
        doReturn(true).when(mSyncService).setDecryptionPassphrase("correct_passphrase");

        mModalDialogManager.clickPositiveButton();

        assertSame(originalBackground, passphraseEditText.getBackground());
        assertNull(mModalDialogManager.getShownDialogModel());
    }

    @Test
    public void testSubmitEmptyPassphraseShowsError() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        PropertyModel model = mModalDialogManager.getShownDialogModel();
        View customView = model.get(ModalDialogProperties.CUSTOM_VIEW);
        TextView verifyingTextView = customView.findViewById(R.id.verifying);

        mModalDialogManager.clickPositiveButton();

        verify(mSyncService, never()).setDecryptionPassphrase(any());
        assertNotNull(mModalDialogManager.getShownDialogModel());
        assertEquals(
                mActivity.getString(R.string.sync_passphrase_incorrect),
                verifyingTextView.getText().toString());
    }

    @Test
    public void testClickCancelButtonDismissesDialog() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        verify(mSyncService).addSyncStateChangedListener(mSyncStateChangedListenerCaptor.capture());
        PropertyModel model = mModalDialogManager.getShownDialogModel();

        mModalDialogManager.clickNegativeButton();

        verify(mSyncService, never()).setDecryptionPassphrase(any());
        verify(mModalDialogManager)
                .dismissDialog(model, DialogDismissalCause.NEGATIVE_BUTTON_CLICKED);
        assertNull(mModalDialogManager.getShownDialogModel());
        verify(mSyncService)
                .removeSyncStateChangedListener(mSyncStateChangedListenerCaptor.getValue());
    }

    @Test
    public void testClickResetLinkOpensSyncDashboard() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        PropertyModel model = mModalDialogManager.getShownDialogModel();
        View customView = model.get(ModalDialogProperties.CUSTOM_VIEW);
        TextView resetText = customView.findViewById(R.id.reset_text);

        Spanned spanned = (Spanned) resetText.getText();
        ClickableSpan[] spans = spanned.getSpans(0, spanned.length(), ClickableSpan.class);
        assertEquals(1, spans.length);

        spans[0].onClick(resetText);

        verify(mCustomTabLauncher).openUrlInCct(mActivity, "https://chrome.google.com/data");
    }

    @Test
    public void testSyncStateChanged_passphraseNoLongerRequired_dismissesDialog() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        verify(mSyncService).addSyncStateChangedListener(mSyncStateChangedListenerCaptor.capture());
        PropertyModel model = mModalDialogManager.getShownDialogModel();

        when(mSyncService.isPassphraseRequiredForPreferredDataTypes()).thenReturn(false);
        mSyncStateChangedListenerCaptor.getValue().syncStateChanged();

        verify(mModalDialogManager).dismissDialog(model, DialogDismissalCause.UNKNOWN);
        assertNull(mModalDialogManager.getShownDialogModel());
    }

    @Test
    public void testSyncStateChanged_engineNotInitialized_dismissesDialog() {
        PassphraseDialog.show(mActivity, mSyncService, mModalDialogManager, mCustomTabLauncher);
        verify(mSyncService).addSyncStateChangedListener(mSyncStateChangedListenerCaptor.capture());
        PropertyModel model = mModalDialogManager.getShownDialogModel();

        when(mSyncService.isEngineInitialized()).thenReturn(false);
        mSyncStateChangedListenerCaptor.getValue().syncStateChanged();

        verify(mModalDialogManager).dismissDialog(model, DialogDismissalCause.UNKNOWN);
        assertNull(mModalDialogManager.getShownDialogModel());
    }
}
