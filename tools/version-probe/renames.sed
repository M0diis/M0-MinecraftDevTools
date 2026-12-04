# Renames that are known and purely mechanical, applied before compiling so they do not hide the other differences.
# 26.x -> 1.21.11
s/GuiGraphicsExtractor/GuiGraphics/g
s/\bextractRenderState\(/render(/g
s/\bextractWidgetRenderState\(/renderWidget(/g
s/\bextractBackground\(/renderBackground(/g
