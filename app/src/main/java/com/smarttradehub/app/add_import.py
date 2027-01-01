import re

file_path = '/data/user/0/ai.antigem/files/home/AndroidProjects/SmartTradeHub/app/src/main/java/com/smarttradehub/app/MainActivity.kt'
with open(file_path, 'r') as f:
    content = f.read()

# Add Menu icon import after Settings
new_content = re.sub(
    r'(import androidx.compose.material.icons.filled.Settings)',
    r'\1\nimport androidx.compose.material.icons.filled.Menu\nimport androidx.compose.material.icons.filled.ContentCopy',
    content
)

with open(file_path, 'w') as f:
    f.write(new_content)
