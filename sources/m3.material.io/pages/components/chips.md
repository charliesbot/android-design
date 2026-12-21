# Chips
Source: https://m3.material.io/components/chips

## Overview

- Use chips to allow user input or to filter information
- Two expressive variants: filter and input
- Four baseline variants: filter, input, assist, and suggestion
- Elevation configuration can be used to provide more visual separation

[IMAGE] 2 expressive chip variants, filter and input, in 2 UIs.

_Filter and input chips feature updated color and corner radii_

#### Availability & resources

#### M3 Expressive update

The expressive update changed the shape and color of filter and input chips, and recommends migrating assist and suggestion chips to buttons. More on M3 Expressive

star

Note:
Expressive is known as vibrant in Compose code.

**Aug 2026**

Variants
- Updated **filter chips** and **input chips** with expressive styles
- People chips are fully rounded in selected and unselected states
- **Assist chips** and **suggestion chips** are recommended to become XS buttons, with square and outlined or elevated styling

Expressive styles:
- Unselected corner radii is 12dp
- Selected state is fully rounded
- For filter, assist, and suggestion: Icon color uses **on surface variant** instead of **primary **
- For assist and suggestion: Label text uses **on surface variant** instead of **on surface**

[IMAGE] Chart showing assist and suggestion chips becoming buttons. Input and filter chips gain expressive corners and color.

_Only **filter chips** and **input chips** are used in expressive_

#### Previous updates

##### Stroke color softened to improve hierarchy

**Aug 2024**

Updated stroke color from **outline** to **outline variant**.

[IMAGE] A chip with a clear outline is now a chip with a subtle outline.

_The stroke color was softened to improve visual hierarchy between chips and buttons_

#### Differences from M2 to M3 baseline

- Color: New color mappings and compatibility with dynamic color
- Shape: Rounded rectangle
- Variants: Action chips have been separated into assist chips and suggestion chips. Choice chips are now a subset of filter chips.

[IMAGE] M2 chip variants.

_M2: Variants of chips are input, choice, filter, and action chips_

[IMAGE] M3 chip variants.

_M3: Variants of chips updated to assist, filter, input, and suggestion chips_

##### People chips

People chips are the smallest representation of a person that contains rich info and actions.

[IMAGE] People chip with round avatar and fully rounded corners.

_People chips contain a person’s info and actions_

## Specs

#### Variants

**Filter** chips and **input** chips have new colors and shapes in the expressive update. **Assist** and **suggestion chips** are no longer recommended, and should be replaced with extra-small buttons.

[IMAGE] 2 expressive chip variants: filter and input.

_- Filter chip
- Input chip_

##### Baseline variants: Filter, suggestion, assist, & input chips

Baseline chips are still available to use, but don’t have the latest color update and corner shapes. Jump to baseline chips specs

[IMAGE] 4 baseline chip variants: assist, filter, input, and suggestion.

_Baseline chips don’t have a fully rounded selection state and lack expressive’s color update_

|

**Variant** |

**M3** |

**M3 Expressive**
|

Input chip |

Available |

Available
|

Filter chips |

Available |

Available
|

Assist chips |

Available |

Not recommended.

Use XS button
|

Suggestion chips |

Available |

Not recommended.

Use XS button

#### Configurations

##### Filter chip: elevated or outlined

[IMAGE] Elevated configurations for an expressive filter chip, offering slight contrast between container and background.

_- Outlined
- Elevated_

##### Input chip: default or avatar

The avatar configuration rounds corners and adds a leading image. Use this configuration for people chips.

[IMAGE] Unselected and selected states for an expressive input chip’s default and avatar configurations.

_- Default
- Avatar_

|

**Category** |

**Configuration** |

**M3** |

**M3 Expressive**
|

Style |

Elevated, outlined |

Available |

Available
|

Input chip shape |

Default, avatar |

Available |

Available

#### Tokens & specs

Select a component variant below to see its elements, attributes, tokens, and values. More on design tokens

#### Anatomy

##### Filter & input chip

[IMAGE] Expressive filter and input chip diagram numbering 4 elements.

_- Container
- Label text
- Trailing icon
- Leading icon_

#### Color

Color values are implemented through design tokens. For design, this means working with color values that correspond with tokens. For implementation, a color value will be a token that references a value. Learn more about design tokens

##### Filter & input chip

[IMAGE] Diagram for expressive filter and input chips numbering 5 color elements.

_Chip color roles used for light and dark themes:
- Outline variant
- On surface variant
- Secondary container
- On secondary container
- Surface container low (optional for outline)_

#### States

States are visual representations used to communicate the status of a component or interactive element. Learn more about interaction states

##### Filter chip

[IMAGE] 24 expressive filter chips showing combinations of elevated, non-elevated, selected, and non-selected styles, and 6 interaction states.

_Selected and unselected filter chip states:
- Enabled
- Disabled
- Hovered
- Focused
- Pressed
- Dragged_

##### Input chip

[IMAGE] 33 expressive input chips illustrating combinations of styles, selection and non-selection, and 6 interaction states.

_Selected and unselected input chip states:
- Enabled
- Disabled
- Hovered
- Focused
- Pressed
- Dragged_

#### Measurements

##### Filter chip measurements

[IMAGE] 3 expressive filter chips with measurements for leading, trailing, and no icon.

_Filter chip padding and size measurements_

##### Input chip measurements

People chips are fully rounded in both selected and unselected states.

[IMAGE] 2 expressive input chips with measurements: 1 with a trailing icon only; 1 with an avatar as a leading icon and a trailing icon.

_Input chip padding and size measurements_

##### Multi-action component

Filter and input chips can have multiple actions. Each action's tap target needs to be at least 48x48dp.

For a filter chip:
- Tapping the left target selects the chip
- Tapping the right target reveals more filter options in a menu

[IMAGE] Diagram showing left and right tap targets for a filter chip.

_Filter chip tap targets allow:
- Selection
- Opening additional filter options_

For an input chip:
- Tapping the left target selects the chip and prepares it to be edited or moved
- Tapping the right target, with a **Remove** icon, deletes the chip

[IMAGE] Diagram showing left and right tap targets for an input chip.

_Input chip tap targets allow:
- Selection
- Deleting the chip_

#### Baseline chips

**Assist** and **suggestion** chips are only available in baseline. They’re no longer recommended in M3 Expressive; use extra-small buttons instead.

##### Tokens & specs

Select a component variant below to see its elements, attributes, tokens, and values.

##### Configurations

###### Elevated or outlined

[IMAGE] Elevated configurations for baseline filter chip variants, offering slight contrast between container and background.

_- Assist, filter, and suggestion chip outlined
- Assist, filter, and suggestion chip elevated_

###### Input chip: default or avatar

[IMAGE] Unselected and selected states for baseline input chips’ default and avatar configurations.

_- Default
- Avatar_

##### Anatomy

###### Suggestion & assist chips

Suggestion and assist chips have the same anatomy in expressive and baseline.

[IMAGE] Baseline assist and suggestion chip diagram numbering 3 elements.

_- Container
- Label text
- Leading icon_

##### Color

Color values are implemented through design tokens. For design, this means working with color values that correspond with tokens. For implementation, a color value will be a token that references a value. Learn more about design tokens

###### Filter chip

[IMAGE] Baseline filter chip diagram numbering 6 color elements.

_Suggestion chip color roles used for light and dark themes:
- Surface container low (optional for outline)
- On surface variant
- On surface
- Outline variant
- On secondary container
- Secondary container_

###### Input chip

[IMAGE] Baseline input chip diagram numbering 7 color elements.

_Suggestion chip color roles used for light and dark themes:
- Primary
- On surface variant
- Outline variant
- On secondary container
- Primary
- Secondary container
- Surface container low (optional for outline)_

###### Assist chip

[IMAGE] Baseline assist chip diagram numbering 4 color elements.

_Assist chip color roles used for light and dark themes:
- Surface container low (optional for outline)
- On surface
- Outline variant
- Primary_

###### Suggestion chip

[IMAGE] Baseline suggestion chip diagram numbering 3 color elements.

_Suggestion chip color roles used for light and dark themes:
- Outline variant
- Surface container low (optional for outline)
- On surface variant_

##### States

States are visual representations used to communicate the status of a component or interactive element. Learn more about interaction states

###### Assist chip

[IMAGE] 36 baseline assist chips illustrating combinations of styles, selection and non-selection, and 6 interaction states.

_Regular and elevated assist chip states:
- Enabled
- Disabled
- Hovered
- Focused
- Pressed
- Dragged_

###### Suggestion chip

[IMAGE] 24 baseline suggestion chips illustrating combinations of styles across 6 interaction states.

_Regular and elevated suggestion chip states:
- Enabled
- Disabled
- Hovered
- Focused
- Pressed
- Dragged_

State specs are in the token module above

##### Measurements

###### Filter chip

[IMAGE] Baseline filter chip measurements, including leading, trailing, and both leading and trailing icons.

_Filter chip padding and size measurements_

|

**Attribute** |

**Baseline** |

**M3 Expressive**
|

Padding between elements |

8dp |

4dp
|

Left/right padding with icon |

8dp |

4dp
|

Corner radius |

8dp |

12dp

###### Input chip

[IMAGE] Baseline input chip, in both default and avatar configurations.

_Input chip padding and size measurements_

|

**Attribute** |

**Baseline** |

**M3 Expressive**
|

Right padding for avatar |

8dp |

4dp
|

Space between elements |

8dp |

4dp
|

Corner radius |

8dp (people chips fully rounded) |

12dp

###### Assist chip

[IMAGE] 3 baseline assist chips with measurements shown for variants with and without a leading icon.

_Assist chip padding and size measurements_

|

**Attribute** |

**Value**
|

Height |

32dp
|

Shape |

8dp corner radius
|

Icon size |

18dp
|

Vertical label text alignment |

Center-aligned
|

Horizontal label text alignment |

Start-aligned
|

Left/right padding |

16dp
|

Left/right padding with icon |

8dp
|

Padding between elements |

8dp

###### Suggestion chip

[IMAGE] 2 baseline suggestion chips with measurements shown for variants with and without a leading icon.

_Suggestion chip padding and size measurements_

|

**Attribute** |

**Value**
|

Container height |

32dp
|

Container shape |

8dp corner radius
|

Icon size |

18dp
|

Vertical label text alignment |

Center-aligned
|

Horizontal label text alignment |

Start-aligned
|

Left/right padding without icon |

16dp
|

Left/right padding with icon |

8dp
|

Padding between elements |

8dp

## Guidelines

[IMAGE] A UI using expressive filter chips to sort restaurants and an email compose UI using expressive input chips for a recipient.

_There are two expressive variants of chips: filter and input_

#### Usage

Chips help people enter information, make selections, or filter content. Use them to help people accomplish their current task faster and easier.

Use buttons for primary choices, like starting or ending tasks. Use chips for secondary choices, like refining results or offering additional options.

[IMAGE] 4 filter chips filtering notes by personal, work, health, and learning.

_Chips can help narrow down results_

##### Choosing a chip

Choose a chip based on its purpose and author:
- For actions, use an assist chip
- To filter results, use a filter chip
- For content generated by a product, use a suggestion chip
- For content generated by a person, use an input chip

[IMAGE] 2 expressive chip variants: filter and input.

_There are two expressive chip variants:
- Use filter chips to narrow down results
- Use input chips for options generated by a person_

##### Filter chips

Filter chips use tags or descriptive words to filter content. They can be a good alternative to button groups, multi-select button groups, or checkboxes when viewing a list or search results.

A leading checkmark icon can be added to the starting edge of the chip to clarify selection.

Write filter chips with nouns that describe the category to **include** in the results. Avoid negative phrases like **Exclude images**.

[IMAGE] 4 filter chips labeled “Docs,” “Slides,” “Sheets,” and “Images” with “Slides” and “Sheets” selected.

_Filter chips rely on tags or descriptive words to filter content_

Tap a chip to select it. Multiple chips can be selected or unselected.

[IMAGE] 6 filter chips representing apartment amenities in a real estate app. 3 selected chips include checkmarks.

_An checkmark can be added to indicate when a filter chip is selected_

[IMAGE] 2 amenities chips and 2 neighborhoods are selected, with chips produced based on previous selections.

_Filter chip suggestions can dynamically change as a person starts to select filters_

Avoid mixing chip set behaviors. All chip sets on a page should be either single-select or multi-select.

[VIDEO] 4 filter chips labeled “Extra soft,” “Soft,” “Medium,” and “Hard.” First, the “Extra soft” chip is selected, then it deselects as the “Medium” chip is selected.

_Filter chips can be set so that selecting a single chip automatically deselects all other chips in the set_

When combined with a menu, the filter chip opens a list of a limited set of selectable options.

Note: Full support for Wiz, with a clear button affordance, is in progress.

[VIDEO CAUTION] In a trail selector mobile app, a person selects the whole chip to change the menu selection from Walking to Cycling.

**CAUTION:** _In compact windows, make sure the whole chip opens the menu. Otherwise, the target area is likely too small to be accessible._

Filter chips can be used with other components, such as search fields and sheets.

[IMAGE] 4 filter chips below a search field.

_Filter chips can be shown underneath a search field_

[IMAGE] Filter chips used as tags in a side sheet on a file application.

_Use a side sheet to organize many filter chips_

Filter chips should be used to present multiple options.

[IMAGE DON'T] Single filter chip option of “Apartment” beneath the header “Category.”

**DON'T:** _Avoid using filter chips to present only a single option_

##### Input chips

Input chips are usually paired with text fields or search. Text input by a user should be converted into input chips.

[IMAGE] Contacts as 2 input chips in a draft event invite.

_Input chips transform text based on a person’s input_

Input chips should be editable when selected.

[VIDEO] Input chip transformed into a contact in the “To” field of an email draft.

_Input chips converted from email addresses are editable_

[VIDEO] Animation showing selection of chip with Backspace key.

_Using the **Backspace** key with the cursor before a chip selects the entire chip. The chip can then be deleted when the user taps the **Backspace** key again._

A single field can contain multiple input chips. These chips can be reordered or moved into other fields. This makes it easy to add, rearrange, and remove contacts.

[IMAGE] 2 input chips in the “To” field of an email draft.

_Multiple input chips can go into one field_

[IMAGE] 1 input chip moved from the “To” field to the “CC” field of an email draft.

_Input chips can be moved from one field to another_

Input chips can expand to show more information or options. A container transform transition pattern is used to reveal additional content.

[VIDEO] Contact input chip expands to show multiple email addresses for that contact.

_Input chips can expand to display contact information_

Input chips can work as custom filter chips.

[IMAGE] Input chips for “Bread,” “Lettuce,” and “Cheese” are used to filter.

_Input chips can be a more flexible way to filter search results, compared to filter chips_

##### Chips vs. buttons in expressive

For expressive, replace all assist and suggestion chips with XS buttons. They have a single action, which is easily replaced by a button. More information on baseline

Input and filter chips should still be used in expressive. They are both multi-action, with functionality that can’t be replaced by buttons.

[IMAGE] Assist and suggestion chips becomes XS buttons.

_Replace single-action chips with XS buttons_

##### Trailing icon

On input chips, the trailing icon is required and must be used to remove the chip.

On filter chips, it's optional, and can be used either to open a menu or remove the chip.

Trailing icons must have a 48x48dp target that doesn't interfere with the chip's primary action (select, edit, drag).

The minimum width for multi-action chips is 88dp. This allows the two touch targets to remain accessible while providing adequate spacing for other chips.

[IMAGE] A chip with 88dp min width has 2 touch targets of 48x48dp.

_Interaction targets for actions like **Edit** or **Close** have a size of 48x48dp. This can be comfortably achieved by setting the minimum container width to 88dp._

##### Leading icon or image (optional)

Chips can contain a leading icon, logo, or circular image. Leading circular images are larger than leading icons, at 24dp rather than 18dp. Use a system icon to help identify a chip's category.

[IMAGE] 2 input chips, one with a leading circular avatar and the other with a leading icon.

_Chips can contain a logo, icon, or circular image_

##### Shadows & elevation

Chip containers can use an elevated configuration if placed on top of an image or dynamic background.

If placed directly on the page, use the outlined configuration instead.

[IMAGE] 3 elevated filter chips above image of tents.

_When on complicated backgrounds, chip containers can be elevated_

[IMAGE DON'T] 4 elevated chips above blank background.

**DON'T:** _Chips shouldn't be elevated when placed directly on the page_

[IMAGE DON'T] Elevated chip in pressed state.

**DON'T:** _Avoid using elevation to indicate a chip's pressed state. Instead, use the visual ripple effect._

##### Label text

Keep labels short. Since chips often scroll horizontally, labels should be 20 characters or fewer to avoid fatigue.

Skip conventional grammar rules, such as articles (find “the” fastest route), to save space.

[IMAGE DO] Filter chip in maps app labeled “Fastest route.”

**DO:** _Keep chip labels short_

[IMAGE DON'T] Filter chip in maps app labeled “Find the fastest route.”

**DON'T:** _Avoid chip labels longer than 20 characters_

#### Placement

Keep an 8dp gap between chips, and maintain 48x48dp target sizes.

[IMAGE] Diagram of margins between a set of chips.

_- Margin between chips
- Margin between each line_

Chips should be used in a set. If space is tight, the set can scroll horizontally, otherwise chips should overflow to the next line. Chips should truncate when the full label can't fit on screen.

Chips can be integrated with other components, like input chips in a text or search field.

[IMAGE] 4 input chips wrapping to 2 rows.

_Input chip sets can wrap to a new row if all chips need to be visible_

[IMAGE] 3 input chips horizontally scrolling.

_Input chip sets can scroll horizontally_

[VIDEO] Animation of overflowed chips in a text field.

_Overflowed chips in a text field should follow the same behavior as regular text. An unfocused text field with overflowed content should display the beginning of the input. Tapping the field snaps the user to the end of the input with the cursor and keyboard active._

##### RTL languages

The trailing icon is always aligned to the end side of the container. It’s placed:
- On the right for left-to-right (LTR) languages, such as English
- On the left for right-to-left (RTL) languages, such as Farsi

[IMAGE] UI in Farsi with right-aligned text and trailing icons on left.

_Place the trailing icon on the left for a RTL language like Farsi_

#### Assist chips (baseline)

Assist chips represent smart or automated actions that can span multiple apps, such as opening a calendar event from the home screen. Assist chips function as though the person asked an assistant to complete the action. They should appear dynamically and contextually in a UI.

In expressive, replace assist chips with XS buttons. As they are single-action, they can’t be toggled, and have no selection state.

[IMAGE] 2 assist chips labeled “Add to my itinerary” and “12 mins from hotel” on map screen about Los Cantantes.

_The text in most assist chips begins with a short verb, like **Get** or **Add**_

[IMAGE] 2 assist chips labeled “Event location” and “Chat” on phone lock screen.

_An assist chip can surface supplemental information like a calendar event, as well as provide contextual actions_

[IMAGE] Assist chip transformed into time picker with radio buttons.

_During an interaction, assist chips can transform into modals, transition into full-screen views of new content, or readjust to display more results inline_

Assist chips can trigger an action or show progress and confirmation.

Write assist chips like buttons: start with a verb. Adjust text dynamically if the state changes, like **Save** to **Saved**.

[VIDEO] Assist chip to “share with Ping” generates means to share over chat, email, and video.

_Tapping an assist chip triggers a contextual action_

[VIDEO] Assist chip showing confirmation upon selection.

_Assist chips can show progress and confirmation feedback_

Assist chips are displayed after primary content, such as below a card or persistently at the bottom of a screen.

[IMAGE] 3 assist chips labeled “Turn on lights,” “Set alarm,” and "Close blinds" on "Welcome home" screen.

_Assist chips should be shown underneath primary content_

#### Suggestion chips (baseline)

Suggestion chips help narrow a person’s intent by presenting dynamically-generated suggestions, such as possible responses or search filters.

Write suggestion chips as nouns or short phrases, depending on context. Avoid exceeding 20 characters when possible.

In expressive, replace suggestion chips with XS buttons. As they are single-action, they can’t be toggled, and have no selection state.

[IMAGE] 3 suggestion chips offering ID options in a photo-recognition app.

_The text labels within suggestion chips are most often nouns or short phrases_

[IMAGE] 3 suggestion chips with automated reply options in a chat app.

_Suggestion chips can offer quick-reply options in a chat or email app_

[IMAGE] 2 visible suggestion chips with search options “What song is this?” and “What are the lyrics?”

_A suggestion chip can help the user start a search_

## Accessibility

#### Use cases

People should be able to do the following with assistive technology:
- Use a chip to perform an action
- Navigate to a chip
- Activate a chip

#### Interaction & style

The chip label needs at least 3:1 contrast with the background.

[IMAGE] UI with chip label that passes 3:1 contrast.

_High contrast helps differentiate chips clustered together_

##### Reflow methods

When there are too many chips to fit on one row, provide a way to display them all at once and avoid scrolling.

**Reflow method:** Use a button as a leading element to reflow the horizontal set. This should shift down the content below and make room for all chips to show.

[VIDEO] Selecting a filter chip pushes chips previously reachable only by scroll below, making them all visible.

_The **Show all** button is used to reflow the set, displaying all chips at once and pushing down the content below_

**Menu method:** Create a leading button to preview all chip categories in a menu. Use this option to avoid shifting the position of the content below.

[VIDEO] Selecting a filter button produces a menu displaying all previously hidden categories.

_The **Show all** leading button shows a menu of chip options, keeping the place of content below_

##### Avoid applying density by default

Don't apply density to chips by default — this lowers their targets below the standard 48x48 CSS pixels. Instead, provide a way to choose a higher density, like selecting a denser layout or changing the theme.

To ensure that this density setting can be easily reverted when it's active, keep all the targets to change it at minimum 48x48 CSS pixels each.

#### Keyboard navigation

|

Keys |

Actions
|

**Tab** |

Moves focus to an enabled chip or chip set
|

**Space** or **Enter** |

Activates, selects, or deselects the focused chip
|

**Backspace** or **Delete** |

Removes currently focused input chip
|

**Arrows** |

Moves focus between chips

#### Labeling elements

The accessibility label for a chip is the chip's label text. Additional actions, like **Remove**, are labeled separately.

Chips should use a **Button** role, with the exception of single-select chips, which should use a **Radio button** role.

[IMAGE] Accessibility label for a chip is the same as the label text: “Hard.”

_The role for single-select chips is **Radio button**_

##### Selection

**Space** or **Enter** toggles selection on the focused chip.
- Single-select chip sets: Only one chip can be selected at a time. Selecting another chip from the set deselects the current one.
- Multi-select chip sets: Multiple chips can be selected at once from the group. They must be focused, and selected, one at a time.

[IMAGE] A multi-select chip for “Slides” has an accessibility label of “Slides” and role of “Button.”

_While multiple chips can be selected, only one can be in focus_

##### Input chip remove action

There are two ways to remove an input chip:
- Focus and select the trailing close chip.
- Press the **Delete** key to remove the entire chip.

[IMAGE] A focused remove action within a chip.

_Focus and select the trailing close icon as a second way to delete input chips_

##### Showing chip interactivity

Material requires that chips use a secondary indicator to show that they are interactive in context, allowing users with low vision and cognitive disabilities to see them.

Use one of the following methods:
- Add a label before the chip group suggesting interaction, such as **Select type**

[IMAGE] Label saying “Select type” above a series of chips, with “Extra soft” selected.

_Labels introducing a chip group can indicate that they are selectable_

- Provide interactive page context, such as **Filter results**, indicating chips can be selected to narrow results

[IMAGE] Page context saying “Filter results” above chips listing different categories.

_Page context can indicate how search results will be narrowed by selecting chips_

- Use the **outline** color role, instead of **outline variant**, to ensure a minimum 3:1 contrast
- Include an interactive chip label, such as **Turn on lights**, or leading icon

[IMAGE] Chips using darker outline to enhance contrast.

_Chips can show they are interactive with a darker outline color stroke_

[IMAGE] A chip labeled “Turn on lights” with a leading icon related to lights.

_Chips can also use a leading icon or label to show interactivity_
