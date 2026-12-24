import React from 'react';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';
import { keyframes, SxProps, Theme } from '@mui/material';
import { PALETTE_COLORS } from '../../theme/theme';

const aiSparklePulse = keyframes`
  0% {
    transform: scale(1) rotate(0deg);
    opacity: 0.9;
    filter: drop-shadow(0 0 2px rgba(217, 183, 99, 0.35));
  }
  50% {
    transform: scale(1.16) rotate(10deg);
    opacity: 1;
    filter: drop-shadow(0 0 7px rgba(217, 183, 99, 0.75));
  }
  100% {
    transform: scale(1) rotate(0deg);
    opacity: 0.9;
    filter: drop-shadow(0 0 2px rgba(217, 183, 99, 0.35));
  }
`;

export interface AISparkleIconProps {
  animated?: boolean;
  fontSize?: 'small' | 'medium' | 'large' | 'inherit';
  sx?: SxProps<Theme>;
}

export const AISparkleIcon: React.FC<AISparkleIconProps> = ({
  animated = false,
  fontSize = 'small',
  sx,
}) => {
  return (
    <AutoAwesomeIcon
      fontSize={fontSize}
      sx={[
        {
          color: PALETTE_COLORS.primary,
          ...(animated
            ? {
                animation: `${aiSparklePulse} 1.8s ease-in-out infinite`,
              }
            : {}),
        },
        ...(Array.isArray(sx) ? sx : [sx]),
      ]}
    />
  );
};
