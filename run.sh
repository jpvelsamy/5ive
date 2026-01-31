#!/bin/bash
#
# 5ive Document Processor - Launch Script
# Starts the Spring Boot application with Embabel Agent Shell
#

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

# Load environment variables from .env if it exists
if [ -f ".env" ]; then
    export $(grep -v '^#' .env | xargs)
fi

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

echo -e "${BLUE}"
echo "  _____ _           "
echo " | ____(_)_   _____ "
echo " |  _| | \ \ / / _ \\"
echo " | |   | |\ V /  __/"
echo " |_|   |_| \_/ \___|"
echo -e "${NC}"
echo "Document Processor with Embabel Agent Framework"
echo "================================================"
echo ""

# Function to check Java version at a path
check_java_version() {
    local java_path="$1/bin/java"
    if [ -x "$java_path" ]; then
        "$java_path" -version 2>&1 | head -1 | cut -d'"' -f2 | cut -d'.' -f1
    else
        echo "0"
    fi
}

# Find Java 21
JAVA21_HOME=""

# Check common locations for Java 21
for candidate in \
    "/usr/lib/jvm/java-21-openjdk-amd64" \
    "/usr/lib/jvm/java-21" \
    "/usr/lib/jvm/temurin-21-jdk-amd64" \
    "/usr/lib/jvm/zulu-21" \
    "$JAVA_HOME"; do
    if [ -d "$candidate" ]; then
        version=$(check_java_version "$candidate")
        if [ "$version" -ge 21 ] 2>/dev/null; then
            JAVA21_HOME="$candidate"
            break
        fi
    fi
done

if [ -z "$JAVA21_HOME" ]; then
    echo -e "${RED}Error: Java 21 not found${NC}"
    echo ""
    echo "Available Java installations:"
    for jvm in /usr/lib/jvm/java-*; do
        if [ -d "$jvm" ]; then
            ver=$(check_java_version "$jvm")
            echo "  $jvm (Java $ver)"
        fi
    done
    echo ""
    echo "Install Java 21 or set JAVA_HOME:"
    echo "  sudo apt install openjdk-21-jdk"
    echo "  export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64"
    exit 1
fi

export JAVA_HOME="$JAVA21_HOME"
export PATH="$JAVA_HOME/bin:$PATH"

JAVA_VERSION=$(check_java_version "$JAVA_HOME")
echo -e "${GREEN}✓${NC} Java $JAVA_VERSION detected (JAVA_HOME=$JAVA_HOME)"

# Check for ANTHROPIC_API_KEY
if [ -z "$ANTHROPIC_API_KEY" ]; then
    echo -e "${YELLOW}⚠${NC} ANTHROPIC_API_KEY not set - LLM features will be disabled"
    echo "  Set it with: export ANTHROPIC_API_KEY='your-key'"
    echo ""
else
    echo -e "${GREEN}✓${NC} ANTHROPIC_API_KEY configured"
fi

# Check if project is built
if [ ! -d "target/classes" ]; then
    echo ""
    echo -e "${YELLOW}Building project...${NC}"
    mvn clean compile -q
    echo -e "${GREEN}✓${NC} Build complete"
fi

echo ""
echo -e "${BLUE}Starting 5ive Shell...${NC}"
echo "Type 'help' for available commands"
echo "================================================"
echo ""

# Run the application
mvn spring-boot:run -q
