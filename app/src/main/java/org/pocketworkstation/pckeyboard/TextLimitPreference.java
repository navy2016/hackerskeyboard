package org.pocketworkstation.pckeyboard;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.text.InputType;
import android.util.AttributeSet;
import lu.knaff.alain.son_of_hacker.R;

public class TextLimitPreference extends EditTextPreference {
    public TextLimitPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        getEditText().setInputType(InputType.TYPE_CLASS_NUMBER);
        getEditText().setSingleLine(true);
    }
    @Override protected void showDialog(Bundle state) {
        super.showDialog(state);
        getEditText().setError(null);
        AlertDialog dialog = (AlertDialog) getDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String text = getEditText().getText().toString().trim();
            try {
                int count = Integer.parseInt(text);
                if (count < 1 || count > 1000) throw new NumberFormatException();
                if (callChangeListener(String.valueOf(count))) setText(String.valueOf(count));
                dialog.dismiss();
            } catch (NumberFormatException e) {
                getEditText().setError(getContext().getString(R.string.text_limit_invalid));
            }
        });
    }
}
