# Android conventions for specific screens

## Settings

- Include only infrequent preferences (keep frequent toggles next to their feature); give app version, licenses, and account management their own destinations outside settings rows.
- Show each setting's current value on the overview; past 15 settings, group into subscreens whose titles match the opening row.
- Lead labels with the setting noun (such as "Notifications" or "Theme"), use switches for binary on/off toggles, and place "Settings" in secondary navigation right above "Help & feedback."

## Onboarding and sign-in

- Show value before asking for permissions or an account; ask for a permission at the moment it is needed after explaining why; make every intro step skippable.
- Lead with passkeys ("Create a passkey," "Sign in") while keeping recovery visible.

## Notifications

- Keep titles under 30 characters, text under 40, and actions to at most three; attach a large icon only when it adds content (circular for a person, square otherwise).
- Match channel importance honestly (HIGH only for time-critical messages, calls, alarms), and open the exact screen the notification refers to on tap.
