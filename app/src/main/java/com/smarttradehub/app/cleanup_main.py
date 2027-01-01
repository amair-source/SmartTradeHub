import re

file_path = '/data/user/0/ai.antigem/files/home/AndroidProjects/SmartTradeHub/app/src/main/java/com/smarttradehub/app/MainActivity.kt'
with open(file_path, 'r') as f:
    content = f.read()

# The clean implementation starts with:
# @OptIn(ExperimentalMaterial3Api::class)
# @Composable
# private fun AiChatTab(activity: ComponentActivity) {
# ...
# }
# 
# I will use a regex to find the two AiChatTab functions and keep only the first (clean) one.

pattern = r'(@OptIn\(ExperimentalMaterial3Api::class\)\n@Composable\nprivate fun AiChatTab\(activity: ComponentActivity\) \{.*?\n\})'
matches = re.findall(pattern, content, re.DOTALL)

if len(matches) > 1:
    # Keep the first match, remove subsequent matches
    new_content = content.replace(matches[1], '')
    with open(file_path, 'w') as f:
        f.write(new_content)
    print("Cleanup successful")
else:
    print("No duplicates found")
