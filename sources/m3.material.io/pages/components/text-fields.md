# Text fields
Source: https://m3.material.io/components/text-fields

## Overview

- Text fields commonly appear in forms and dialogs
- Two variants: filled and outlined
- The text field’s state (empty, populated, error) should be visible at a glance
- Keep labels and error messages brief and actionable

[IMAGE] Expressive, filled text fields in connected and standard arrangements.

_Text fields have an updated color and rounded shape that aligns with expressive_

#### Availability & resources

#### M3 Expressive update

The expressive update changed the color, layout, and shape of filled and outlined text fields, and removed the active indicator. More on M3 Expressive

**June 2026**

Variants and naming:
- Updated **filled text field** and **outlined text field** with expressive styles

Expressive styles:
- Removed active indicator
- Updated to fully-round shape from square shape
- Moved label on **outlined text field** to match filled text field placement
- Label text changed from **primary** to **on surface variant**. Filled surface container changed from **container** to **surface container**.

[IMAGE] Expressive filled and outlined text fields.

_- Filled text field
- Outlined text field_

#### Differences from M2 to M3 baseline

- Color: New color mappings and compatibility with dynamic color

[IMAGE] A filled and outlined text field with M3 color mappings.

_Text fields have new color mappings_

## Specs

#### Variants

Filled and outlined text fields have an expressive style with rounded corners, updated colors, and a compact design.

[IMAGE] Empty and populated filled and outlined expressive text fields.

_- Filled
- Outlined_

#### Baseline variants

Baseline filled and outlined text field variants are still available to use, but don’t have the latest visual style and shape. See baseline text field specs

[IMAGE] Baseline variants for filled and outlined text fields.

_Baseline filled text field (1) and outlined text field (2) are supported, but the new expressive text field is recommended for new designs_

|

**Variant** |

**M3** |

**M3 Expressive**
|

Filled text field |

Available |

Available
|

Outlined text field |

Available |

Available

#### Tokens & specs

Select a component variant below to see its elements, attributes, tokens, and their values. Learn about design tokens

#### Anatomy

[IMAGE] Diagram labeling the 10 parts of a filled expressive text field’s anatomy.

_- Container
- Leading icon (optional)
- Label text in empty field
- Trailing icon (optional)
- Supporting text (optional)
- Suffix (optional)
- Input text in populated field
- Caret
- Label text in populated field
- Prefix (optional)_

[IMAGE] Diagram labeling the 10 parts of an outlined expressive text field’s anatomy.

_- Outline
- Leading icon (optional)
- Label text in empty field
- Trailing icon (optional)
- Supporting text (optional)
- Suffix (optional)
- Input text in populated field
- Caret
- Label text in populated field
- Prefix (optional)_

##### Optional anatomy & layout

[IMAGE] 7 different arrangements of optional anatomy and layouts for empty and populated filled text fields, expressive version.

_Empty and populated filled text fields with:
- Supporting text
- Trailing icon
- Leading icon
- Leading and trailing icons
- Prefix
- Suffix
- Multi-line text field_

#### Color

Color values are implemented through design tokens. For design, this means working with color values that correspond with tokens. For implementation, a color value will be a token that references a value. Learn more about design tokens

[IMAGE] Diagrams of empty and populated expressive text fields, filled and outlined variants, showing 9 color mappings in light and dark themes.

_Filled and outlined text field color roles used for light and dark themes:
- Surface container
- On surface variant
- On surface variant
- On surface variant
- On surface variant
- On surface variant
- On surface
- Outline
- Primary_

#### States

States are visual representations used to communicate the status of a component or interactive element. Learn more about interaction states

##### Filled text field

[IMAGE] Empty and populated expressive, filled text fields showing enabled, focused, hovered, error, and disabled states.

_- Enabled (empty)
- Focused (empty)
- Hovered (empty)
- Error (empty)
- Disabled (empty)
- Enabled (populated)
- Focused (populated)
- Hovered (populated)
- Error (populated)
- Disabled (populated)_

##### Outlined text field

[IMAGE] Empty and populated expressive, outlined text fields, showing enabled, focused, hovered, error, and disabled states.

_- Enabled (empty)
- Focused (empty)
- Hovered (empty)
- Error (empty)
- Disabled (empty)
- Enabled (populated)
- Focused (populated)
- Hovered (populated)
- Error (populated)
- Disabled (populated)_

#### Measurements

[IMAGE] 2 diagrams showing layout values and padding for filled and outlined expressive text fields.

_- Padding and size measurements for filled expressive text fields
- Padding and size measurements for outlined expressive text fields_

##### Customizing text fields

Grouping together related fields can be achieved by adjusting text field corner radius and reducing spacing between text fields.

[IMAGE] 2 diagrams showing corner radii and spacing for standard and connected layouts for filled text fields.

_- Corner radius specifications and spacing for connected fields
- Corner radius specifications and spacing for standard fields_

#### Baseline text fields

Baseline text fields provide Material's core functionality. Use expressive text fields for an updated visual style and shape. Learn more about expressive text fields

##### Tokens & specs

Select a token set to view in the table's menu. Baseline time picker token sets are organized into filled and outlined sets. Learn more about design tokens

##### Anatomy

[IMAGE] Diagram labeling the 9 parts of a baseline filled text field’s anatomy.

_- Leading icon (optional)
- Label text in populated field
- Caret
- Input text in populated field
- Trailing icon (optional)
- Focused active indicator
- Label text in empty field
- Supporting text (optional)
- Container_

[IMAGE] Diagram labeling the 9 parts of a baseline outlined text field’s anatomy.

_- Leading icon (optional)
- Label text in populated field
- Caret
- Input text in populated field
- Trailing icon (optional)
- Focused active indicator
- Label text in empty field
- Supporting text (optional)
- Outline_

##### Color

Color values are implemented through design tokens. For design, this means working with color values that correspond with tokens. For implementation, a color value will be a token that references a value. Learn more about design tokens

[IMAGE] Diagrams of empty and populated baseline text fields, filled and outlined variants, showing 12 color mappings.

_- Surface container highest
- On surface variant
- On surface variant
- Primary
- On surface variant
- Primary
- Primary
- On surface
- On surface
- Primary
- On surface variant
- On surface variant_

##### States

States are visual representations used to communicate the status of a component or interactive element. Learn more about interaction states

###### Filled text field

[IMAGE] Empty and populated baseline, filled text fields showing enabled, focused, hovered, error, and disabled states.

_- Enabled (empty)
- Focused (empty)
- Hovered (empty)
- Error (empty)
- Disabled (empty)
- Enabled (populated)
- Focused (populated)
- Hovered (populated)
- Error (populated)
- Disabled (populated)_

###### Outlined text field

[IMAGE] Empty and populated baseline, outlined text fields, showing enabled, focused, hovered, error, and disabled states.

_- Enabled (empty)
- Focused (empty)
- Hovered (empty)
- Error (empty)
- Disabled (empty)
- Enabled (populated)
- Focused (populated)
- Hovered (populated)
- Error (populated)
- Disabled (populated)_

##### Measurements

Compared to expressive, filled and outline variants have different text heights and padding measurements for the text field and supporting text.

[IMAGE] 2 diagrams showing layout values and padding for filled and outlined baseline text fields.

_- Padding and size measurements for filled text field
- Padding and size measurements for outlined text field_

|

**Attribute** |

**Baseline variants** |

**Expressive variants**
|

Left and right padding inside text field |

12dp |

16dp
|

Supporting text inset padding  |

12dp |

16dp
|

Supporting text and character counter top padding |

4dp |

2dp
|

Supporting text height |

16dp |

12dp
|

Corner radius |

4dp |

16dp

## Guidelines

[IMAGE] 2 UIs showing forms with expressive filled text fields in connected and standard arrangements.

_Text fields can be standalone or grouped depending on the complexity of the page_

#### Usage

Use a text field for entering text into a UI, such as contact or payment information.

Ideal text field width will vary depending on window size. They should only span full-width on compact windows. Use multiple panes on large and extra-large windows to shorten the fields.

[IMAGE] Mobile UI of contact form with several text fields.

_A text field can be used to enter personal information in a contact form_

Filled has a container fill. Outlined has no container fill.

Filled text fields should be used by default. Only use outlined text fields when filled text fields have low contrast.

Use only one kind of text field variant per form.

[IMAGE] Side by side view of a populated and unpopulated filled text field.

_Filled text fields have a set container color_

[IMAGE] Side by side view of a populated and unpopulated outlined text field.

_Outlined text fields have no fill color_

[IMAGE DON'T] Filled text field with insufficient contrast with container.

**DON'T:** _Don’t use a filled text field when the background surface is too similar to the container_

[IMAGE DO] Outlined text field that gives correct contrast with container.

**DO:** _Use an outlined text field when sharper contrast is needed_

[IMAGE DON'T] Filled text fields with one outlined text field on the same form.

**DON'T:** _Don’t use a mix of filled and outlined text fields in the same page_

#### Layout

A text field can display input text in different layouts:
- **Single-line text** scrolls horizontally as text reaches the edge. Don't use when a long response is needed.
- **Multi-line text** grows vertically as text is entered. Use to keep initial layouts compact while adapting to changing size.
- **Fixed-height text** maintains an expanded vertical length. On web, use instead of multi-line fields to encourage longer responses.

[VIDEO] Text field with very long input text that scrolls sideways.

_**Single-line** allows the text string to continue horizontally without adding vertical length_

[VIDEO] Text field with very long input text that wraps into a second line, expanding the text field container.

_**Multi-line** adds vertical length as needed_

[VIDEO] Text area with enough space to allow a very long input text to wrap into a second line without the need to expand the container.

_**Fixed height** maintains longer vertical length, and scrolls as needed_

##### Space for text between standard fields

Spacing between standard text fields should be consistent and balanced. The minimum space of 20dp allows for error messages and supporting text without shifting surrounding content.

[IMAGE] Standard text fields with 20dp spacing between each field.

_The 20dp space between fields leaves room for necessary text_

##### Label text

Text fields need label text to inform people what information is requested. Don’t truncate label text or wrap it to multiple lines.

Label text should:
- Always be visible
- Align with the input text
- Be short and clear
- Sit vertically centered
- Move to the top of the container when focused or filled

[VIDEO] Animation of 2 text fields’ label text changing position when empty and populated.

_Label text should always be visible. When the field is selected, the label text moves from the middle of the text field to the top on both filled and outlined._

[IMAGE DON'T] Text field label text that’s too long to fully display inside the text field container.

**DON'T:** _Don’t truncate label text. Keep it short, clear, and fully visible._

[IMAGE DON'T] Text field with very long label text split into 2 lines.

**DON'T:** _Don’t allow label text to extend multiple lines_

##### Indicating required text fields

All required fields must be clearly identified. This can be accomplished by:
- A note explaining all fields are required or optional
- "Required" or “Optional” as supporting text
- Adding an asterisk to required fields, and an explanation of the asterisk, ideally in the same color

[IMAGE] Mobile UI of a contact form showing supporting text below the text field, indicating an input is required.

_When most text fields in a form are required, indicate optional fields using supporting text_

[IMAGE] A text field listing apartment or suite as required through use of supporting text.

_Supporting text can mark required fields_

##### Prefix & suffix text

Use prefix and suffix text to show entry limits and what kind of information is required. Input text can be right aligned when using a suffix.

[IMAGE] Text field with a currency prefix before the input text.

_Prefix text can include icons, like a currency symbol_

[IMAGE] Text field with a suffix after the input text indicating a maximum input of 100.

_Suffix text can show units of measure, like a maximum allowable amount_

[IMAGE] Text field with a suffix after the input text indicating an email address.

_Suffix text can display fixed details after input text, like an email domain_

##### Supporting text & counters

Supporting text should ideally be one line, but can wrap to multiple lines. It should always be visible.

Use character or word counters when text fields have length limits.

[IMAGE] A text field with supporting text on the leading edge and a character counter aligned on the trailing edge.

_Length limits should appear as character or word counters_

##### Read-only fields

Read-only text fields display pre-filled text that can’t be edited.

Use supporting text to mark as read-only.

[IMAGE] Read-only filled text field.

_A read-only text field can’t be altered_

##### Error text

Replace supporting text with error text when a text field is invalid. This maintains layout height without pushing content down.

When adding error text:
- If only one error is possible, error text should describe how to fix it
- If multiple errors are possible in the same field, error text should describe how to fix the most likely error

[VIDEO] Mobile UI of a sign up form indicating an invalid entry, and a hint on how to resolve appearing as supporting text below the container.

_Error text replaces supporting text, explaining how to fix the entry_

[IMAGE DON'T] Mobile UI of a sign up form with an invalid text field entry. The regular supporting text remains above the error message.

**DON'T:** _Don't add error text in addition to supporting text, as it shifts content_

[IMAGE CAUTION] Mobile UI of a sign up form with an invalid text field entry. The error message wraps to 2 lines.

**CAUTION:** _Longer errors can wrap to multiple lines as long as spacing between fields adjusts automatically. Avoid very long errors._

##### Error icon

Use an error icon when showing an error state. This provides an additional indicator.

[IMAGE] Filled text field with error message and trailing error icon.

_The error icon can serve as a second visual indicator for errors_

##### Icons & images

Icons, buttons, and images can be added to text fields. Common use cases:
- **Icon button**
Text fields can have nested icon buttons for actions like date pickers or microphone input. Make sure the button and text field both meet minimum tap targets.
- **Success and error icons**
- **Clear text**
A clear icon button is part of the text field by default.
- **Start voice input**
A microphone icon indicates voice input is available.
- **Dropdown arrow for a menu**
A dropdown arrow indicates that a text field has a nested selection menu.
- **Image**
An image can help contextualize the required input, such as a credit card type. Images must be 24dp in height, allowing for optimal top and bottom padding within the field.

[IMAGE] Side by side view of text fields with different icons and images as leading and trailing elements within the container.

_- Icon signifier
- Success or error icon
- Clear icon
- Voice input icon
- Dropdown arrow icon
- Image_

#### Adaptive design

##### Large screen layouts

Text fields shouldn’t span the full width of expanded, large, or extra-large breakpoints, as it impacts readability.

Instead, consider using columns, multi-pane layouts, or containers to limit the maximum width of the text field.

[IMAGE DON'T] Large breakpoint with text fields spanning the complete width of the screen.

**DON'T:** _At expanded or larger breakpoints, avoid long, full-width text fields_

[IMAGE DO] Compact UI for creating a new album with text fields spanning the entire width.

**DO:** _At compact breakpoints, text fields can span the full width of a window_

[IMAGE DO] Larger breakpoint showing text fields bordered by image to contain width.

**DO:** _For medium and expanded breakpoints, text fields should be bound by flexible margins, containers, or placed alongside other elements_

##### RTL languages

All elements of the text field, including text entry and icon placement, should be reversed in right-to-left (RTL) languages.

Only reverse icon symbols according to the bidirectionality & RTL guidelines.

[IMAGE] A RTL text field with icon and supporting text flipped in position.

_In RTL languages, text should input from the right, and icon placement should be flipped. Shown in English as an example._

#### Connected text fields

Text fields can be customized to group a small number of related text fields together, making content easier to digest.

Note: This behavior is not built into the component itself. It must be set for each use.

[IMAGE] 2 UIs showing sign-in and account creation forms using connected text fields to group personal information.

_Connected fields create relationships between similar kinds of content_

Only group three text fields or fewer. If more fields are needed, use drop down fields for additional options.

[IMAGE DO] 3 connected text fields with related information.

**DO:** _Group three or fewer text fields together_

[IMAGE DON'T] A contact form with 5 connected text fields.

**DON'T:** _Avoid grouping more than three text fields_

##### Don’t group error text for multiple connected fields

Error text on connected fields should appear below the impacted text field, pushing down the next connected field.

Once the error is resolved, the text fields should reconnect.

[IMAGE] Connected text fields with error text pushing apart two rows of fields.

_Errors in connected fields still appear beneath each field_

##### Connected text fields only have one line of error text

Error text on connected text fields must be one line only.

If the error text looks like it may wrap to a second line, use standard text fields instead.

[IMAGE DON'T] Error text on a connected field incorrectly wraps to a second line.

**DON'T:** _If a second line of error text is needed, don’t connect the text fields_

## Accessibility

#### Use cases

People should be able to use assistive technology to:
- Navigate to and activate a text field
- Input information into a text field
- Receive and understand supporting text and error messages
- Navigate to and select interactive icons

#### Interaction & style

An active state is shown by:
- Cursor and cancel icon appearing
- Label moving upward

[IMAGE] 2 filled text fields both empty and populated, with label position, cancel icon, and cursor indicating active states.

_For both filled (1) and outlined (2), the label moves to the edge of the container when active_

Label and input text must provide at least 4:5:1 contrast with the background and container color. Icons must provide at least 3:1 contrast.

[IMAGE DO] A filled text field with label text that passes the minimum contrast of 4:5:1 for text, and 3:1 for icons.

**DO:** _Make sure the label text has a minimum contrast of 4:5:1 with the background, and icons have a minimum contrast of 3:1_

[IMAGE DON'T] A filled text field with label text that fails the minimum contrast of 4:5:1 for text, and 3:1 for icons.

**DON'T:** _Don't choose colors that won't pass Material's minimum contrast of 4:5:1 for label text, or 3:1 for icons_

#### Keyboard navigation

|

Keys |

Actions
|

**Tab** |

Focus lands on leading icon button, if present, then text field. Skips focus if disabled.

#### Labeling elements

The accessibility label for a text field is the same as the text field label text. The role is **Input field**.

[IMAGE] The text field and accessibility label are both “email,” with “input field” as role.

_A text field’s label should include its UI text_

##### Icons & buttons

Icon button labels should explain the action, like **Show password**, or **Hide password**.

When an icon isn’t a button, label the status or intent, like **Error**.

[IMAGE] The trailing icon’s accessibility label is “show password.” The role is “button.”

_When a text field’s trailing icon acts as a button, the accessibility label should clarify its function, while the role explains the component type_

##### Supporting text

Supporting text should be included as helper text description, like the **aria-describedby** field on web.

As a fallback, the main label can contain both label text and supporting text.

[IMAGE] A text field’s accessibility label reads has “contact email,” for label, “input field” for role, and “enter a company email address” for description.

_Include a text field’s supporting text in a separate accessibility label_

##### Errors

When there’s an error, the role is **Alert**, and supporting text is replaced by an error message.

[IMAGE] The text field accessibility label is: UI text “Enter a 5-digit zip code.” The role is “Alert.”

_Text field error messages should use an **Alert** role_

##### Counters

The character counter's accessibility label tells people how many characters they can enter into the text field.

[IMAGE] A character counter's accessibility label reads: “Character count, 148 of 200 characters entered.”

_The character counter’s label should include current characters and total allowable characters_

##### Asterisks in required fields

Asterisks can be used to mark required fields.

When using an asterisk in the label text, include it in the accessibility label.

[IMAGE] Accessibility label reads: “Username.” The role is “input field.”

_Include an asterisk in accessibility label if it’s included in the label text_
