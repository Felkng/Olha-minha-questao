import React from 'react';
import {
  Box,
  TextField,
  InputAdornment,
  MenuItem,
  Select,
  FormControl,
  InputLabel,
  Paper,
  Button,
  Chip,
  Stack,
  Typography,
  Autocomplete,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import ClearIcon from '@mui/icons-material/Clear';
import { Area, FilterState, Origin, Subject, Test } from '../../types';
import { PALETTE_COLORS } from '../../theme/theme';
import { useAuth } from '../../context/AuthContext';

interface SearchBarProps {
  filters: FilterState;
  onFilterChange: (filters: FilterState) => void;
  origins: Origin[];
  areas: Area[];
  subjects?: Subject[];
  tests: Test[];
  totalResults: number;
}

export const SearchBar: React.FC<SearchBarProps> = ({
  filters,
  onFilterChange,
  origins,
  areas,
  subjects = [],
  tests,
  totalResults,
}) => {
  const { requireAuth } = useAuth();
  const [searchTerm, setSearchTerm] = React.useState(filters.search);

  // Sync internal search term when external filters.search changes (e.g. Clear Filters)
  React.useEffect(() => {
    setSearchTerm(filters.search);
  }, [filters.search]);

  // Debounce search update to avoid firing requests on every keystroke
  React.useEffect(() => {
    const timer = setTimeout(() => {
      if (searchTerm !== filters.search) {
        onFilterChange({ ...filters, search: searchTerm });
      }
    }, 350);

    return () => clearTimeout(timer);
  }, [searchTerm]);

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      onFilterChange({ ...filters, search: searchTerm });
    }
  };

  const hasActiveFilters =
    filters.search !== '' ||
    filters.type !== 'all' ||
    filters.originId !== '' ||
    filters.areaId !== '' ||
    (filters.subjectId !== undefined && filters.subjectId !== '') ||
    filters.year !== '' ||
    filters.testId !== '' ||
    Boolean(filters.difficulty) ||
    Boolean(filters.standaloneOnly) ||
    Boolean(filters.answeredStatus);

  const handleClear = () => {
    setSearchTerm('');
    onFilterChange({
      search: '',
      type: 'all',
      originId: '',
      areaId: '',
      subjectId: '',
      year: '',
      testId: '',
      difficulty: '',
      standaloneOnly: false,
      answeredStatus: '',
      sort: 'recent',
    });
  };

  const availableSubjects = filters.areaId
    ? subjects.filter((s) => s.areaId === filters.areaId)
    : subjects;

  return (
    <Box sx={{ mb: 4 }}>
      <Paper
        elevation={0}
        sx={{
          p: { xs: 2, md: 2.5 },
          borderRadius: 1,
          border: '1px solid',
          borderColor: 'divider',
          backgroundColor: 'background.paper',
        }}
      >
        {/* Main Search Input */}
        <Box sx={{ display: 'flex', gap: 1.5, mb: 2 }}>
          <TextField
            fullWidth
            placeholder="Pesquise por enunciado, palavras-chave, número da questão ou disciplina..."
            value={searchTerm}
            onChange={(e) => setSearchTerm(e.target.value)}
            onKeyDown={handleKeyDown}
            InputProps={{
              startAdornment: (
                <InputAdornment position="start">
                  <SearchIcon sx={{ color: PALETTE_COLORS.primary }} />
                </InputAdornment>
              ),
              sx: { height: 48 },
            }}
          />
        </Box>

        {/* Filters Row */}
        <Box
          sx={{
            display: 'grid',
            gridTemplateColumns: {
              xs: '1fr',
              sm: 'repeat(2, 1fr)',
              md: 'repeat(3, 1fr)',
              lg: 'repeat(auto-fit, minmax(160px, 1fr))',
            },
            gap: 1.5,
          }}
        >
          {/* Status de Resposta */}
          <FormControl size="small" fullWidth>
            <InputLabel id="answered-status-select-label">Status</InputLabel>
            <Select
              labelId="answered-status-select-label"
              label="Status"
              value={filters.answeredStatus || ''}
              onChange={(e) => {
                const nextValue = e.target.value as '' | 'ANSWERED' | 'UNANSWERED';
                if (!nextValue) {
                  onFilterChange({ ...filters, answeredStatus: '' });
                  return;
                }
                requireAuth('filtrar questões por status de resposta', () => {
                  onFilterChange({ ...filters, answeredStatus: nextValue });
                });
              }}
            >
              <MenuItem value="">Todas</MenuItem>
              <MenuItem value="ANSWERED">Já respondidas</MenuItem>
              <MenuItem value="UNANSWERED">Não respondidas</MenuItem>
            </Select>
          </FormControl>

          {/* Dificuldade */}
          <FormControl size="small" fullWidth>
            <InputLabel id="difficulty-select-label">Dificuldade</InputLabel>
            <Select
              labelId="difficulty-select-label"
              label="Dificuldade"
              value={filters.difficulty || ''}
              onChange={(e) =>
                onFilterChange({
                  ...filters,
                  difficulty: e.target.value,
                })
              }
            >
              <MenuItem value="">Todas</MenuItem>
              <MenuItem value="FACIL">Fácil (≥ 80%)</MenuItem>
              <MenuItem value="MEDIA">Média (50% - 79%)</MenuItem>
              <MenuItem value="DIFICIL">Difícil (&lt; 50%)</MenuItem>
            </Select>
          </FormControl>

          {/* Tipo */}
          <FormControl size="small" fullWidth>
            <InputLabel id="type-select-label">Tipo</InputLabel>
            <Select
              labelId="type-select-label"
              label="Tipo"
              value={filters.type}
              onChange={(e) =>
                onFilterChange({
                  ...filters,
                  type: e.target.value as 'all' | 'questions' | 'tests',
                })
              }
            >
              <MenuItem value="all">Todas as Categorias</MenuItem>
              <MenuItem value="questions">Apenas Questões</MenuItem>
              <MenuItem value="tests">Apenas Provas</MenuItem>
            </Select>
          </FormControl>

          {/* Banca / Origem */}
          <Autocomplete
            size="small"
            fullWidth
            options={origins}
            getOptionLabel={(option) => (typeof option === 'string' ? option : option.name)}
            value={origins.find((orig) => orig.id === filters.originId) || null}
            onChange={(_e, newValue) => {
              onFilterChange({
                ...filters,
                originId: newValue ? newValue.id : '',
              });
            }}
            isOptionEqualToValue={(option, value) => option.id === value.id}
            renderInput={(params) => (
              <TextField {...params} label="Banca / Origem" placeholder="Todas as bancas" />
            )}
          />

          {/* Área do Conhecimento */}
          <Autocomplete
            size="small"
            fullWidth
            options={areas}
            getOptionLabel={(option) => (typeof option === 'string' ? option : option.name)}
            value={areas.find((area) => area.id === filters.areaId) || null}
            onChange={(_e, newValue) => {
              onFilterChange({
                ...filters,
                areaId: newValue ? newValue.id : '',
                subjectId: '', // Reset subject if area changes
              });
            }}
            isOptionEqualToValue={(option, value) => option.id === value.id}
            renderInput={(params) => (
              <TextField {...params} label="Área" placeholder="Todas as áreas" />
            )}
          />

          {/* Matéria (Subject) */}
          <Autocomplete
            size="small"
            fullWidth
            options={availableSubjects}
            getOptionLabel={(option) => (typeof option === 'string' ? option : option.name)}
            value={availableSubjects.find((s) => s.id === filters.subjectId) || null}
            onChange={(_e, newValue) => {
              onFilterChange({
                ...filters,
                subjectId: newValue ? newValue.id : '',
              });
            }}
            isOptionEqualToValue={(option, value) => option.id === value.id}
            renderInput={(params) => (
              <TextField {...params} label="Matéria" placeholder="Todas as matérias" />
            )}
          />

          {/* Ano */}
          <Autocomplete
            size="small"
            fullWidth
            options={[2026, 2025, 2024, 2023, 2022, 2021, 2020, 2019, 2018]}
            getOptionLabel={(option) => String(option)}
            value={filters.year !== '' ? Number(filters.year) : null}
            onChange={(_e, newValue) => {
              onFilterChange({
                ...filters,
                year: newValue !== null ? newValue : '',
              });
            }}
            isOptionEqualToValue={(option, value) => option === value}
            renderInput={(params) => (
              <TextField {...params} label="Ano" placeholder="Todos os anos" />
            )}
          />

          {/* Prova Específica */}
          <Autocomplete
            size="small"
            fullWidth
            options={tests}
            getOptionLabel={(option) => (typeof option === 'string' ? option : option.name)}
            value={tests.find((t) => t.id === filters.testId) || null}
            onChange={(_e, newValue) => {
              onFilterChange({
                ...filters,
                testId: newValue ? newValue.id : '',
              });
            }}
            isOptionEqualToValue={(option, value) => option.id === value.id}
            renderInput={(params) => (
              <TextField {...params} label="Prova" placeholder="Todas as provas" />
            )}
          />
        </Box>

        {/* Active Filter Chips & Results Count */}
        <Box
          sx={{
            display: 'flex',
            flexWrap: 'wrap',
            alignItems: 'center',
            justifyContent: 'space-between',
            mt: 2,
            pt: 1.5,
            borderTop: '1px solid',
            borderColor: 'divider',
            gap: 1,
          }}
        >
          <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap">
            <Typography variant="caption" sx={{ color: 'text.secondary', fontWeight: 600, mr: 1 }}>
              RESULTADOS: {totalResults}
            </Typography>

            {filters.search && (
              <Chip
                size="small"
                label={`Busca: "${filters.search}"`}
                onDelete={() => onFilterChange({ ...filters, search: '' })}
                sx={{ borderColor: PALETTE_COLORS.primary }}
                variant="outlined"
              />
            )}
            {filters.difficulty && (
              <Chip
                size="small"
                label={`Dificuldade: ${filters.difficulty === 'FACIL' ? 'Fácil' : filters.difficulty === 'MEDIA' ? 'Média' : 'Difícil'}`}
                onDelete={() => onFilterChange({ ...filters, difficulty: '' })}
                variant="outlined"
              />
            )}
            {filters.type !== 'all' && (
              <Chip
                size="small"
                label={`Tipo: ${filters.type === 'questions' ? 'Questões' : 'Provas'}`}
                onDelete={() => onFilterChange({ ...filters, type: 'all' })}
                variant="outlined"
              />
            )}
            {filters.originId !== '' && (
              <Chip
                size="small"
                label={`Banca: ${origins.find((o) => o.id === filters.originId)?.name || filters.originId}`}
                onDelete={() => onFilterChange({ ...filters, originId: '' })}
                variant="outlined"
              />
            )}
            {filters.areaId !== '' && (
              <Chip
                size="small"
                label={`Área: ${areas.find((a) => a.id === filters.areaId)?.name || filters.areaId}`}
                onDelete={() => onFilterChange({ ...filters, areaId: '', subjectId: '' })}
                variant="outlined"
              />
            )}
            {filters.subjectId !== undefined && filters.subjectId !== '' && (
              <Chip
                size="small"
                label={`Matéria: ${subjects.find((s) => s.id === filters.subjectId)?.name || filters.subjectId}`}
                onDelete={() => onFilterChange({ ...filters, subjectId: '' })}
                variant="outlined"
              />
            )}
            {filters.year !== '' && (
              <Chip
                size="small"
                label={`Ano: ${filters.year}`}
                onDelete={() => onFilterChange({ ...filters, year: '' })}
                variant="outlined"
              />
            )}
            {filters.testId !== '' && (
              <Chip
                size="small"
                label={`Prova: ${tests.find((t) => t.id === filters.testId)?.name || filters.testId}`}
                onDelete={() => onFilterChange({ ...filters, testId: '' })}
                variant="outlined"
              />
            )}
            {filters.standaloneOnly && (
              <Chip
                size="small"
                label="Apenas Avulsas"
                onDelete={() => onFilterChange({ ...filters, standaloneOnly: false })}
                color="primary"
                variant="outlined"
              />
            )}
            {filters.answeredStatus && (
              <Chip
                size="small"
                label={`Status: ${filters.answeredStatus === 'ANSWERED' ? 'Já respondidas' : 'Não respondidas'}`}
                onDelete={() => onFilterChange({ ...filters, answeredStatus: '' })}
                color="primary"
                variant="outlined"
              />
            )}
          </Stack>

          {hasActiveFilters && (
            <Button
              size="small"
              startIcon={<ClearIcon fontSize="small" />}
              onClick={handleClear}
              sx={{ color: 'text.secondary', fontSize: '0.8rem' }}
            >
              Limpar Filtros
            </Button>
          )}
        </Box>
      </Paper>
    </Box>
  );
};
