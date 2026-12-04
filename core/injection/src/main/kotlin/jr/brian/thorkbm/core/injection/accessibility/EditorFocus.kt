package jr.brian.thorkbm.core.injection.accessibility

/**
 * A text field that has input focus, as the accessibility input method sees it. Only what tells one field from
 * another: the app, the view id and the field name. Never its text.
 */
data class EditorFocus(val packageName: String, val fieldId: Int, val fieldName: String?)
